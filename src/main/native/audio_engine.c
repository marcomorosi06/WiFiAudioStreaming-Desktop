/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or – as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 *
 * --------------------------------------------------------------------------
 * audio_engine.c
 *
 * Native audio capture engine for WiFi Audio Streaming Desktop.
 * Implements audio loopback (capturing what is being played) via:
 * - Windows : WASAPI Loopback (no virtual driver required)
 * - Linux   : PulseAudio/PipeWire (monitor of the default or chosen sink)
 * - macOS   : stub — delegated to audio_engine_mac.m (ScreenCaptureKit)
 *
 * JNI Interface exposed to Kotlin (package com.marcomorosi.wfas):
 *
 * boolean AudioEngine_nativeStart(int sampleRate, int channels, int bufferFrames)
 * boolean AudioEngine_nativeRead(short[] outBuf, int numSamples)
 * boolean AudioEngine_nativeSelectCaptureDevice(String id)  null = automatic
 * String[] AudioEngine_nativeListCaptureDevices()            Windows: id, name, "1" if default
 * int     AudioEngine_nativeCaptureState()                   why a capture ended (macOS)
 * void    AudioEngine_nativeStop()
 * String  AudioEngine_nativeGetError()
 */

#if defined(__linux__) && !defined(_GNU_SOURCE)
#define _GNU_SOURCE     /* pipe2 */
#endif

#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <stdarg.h>

#if defined(_WIN32)
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#else
#include <pthread.h>
#include <unistd.h>
#endif

/* ─────────────────────────────────────────────────────────────────────────────
 * Stato condiviso (thread-safe: scritto da start/stop, letto da read)
 * ───────────────────────────────────────────────────────────────────────────*/

static char g_last_error[512] = {0};

static int g_debug = 0;

#define AE_LOG(...) do { if (g_debug) fprintf(stderr, __VA_ARGS__); } while (0)

/* -- ae_squeeze: in_frames into out_frames (out < in), linear ----------------
 * Used to recover a capture backlog gradually instead of cutting it (a cut is
 * an audible gap): a read takes about 1% more input than it returns.
 * The first and the last frame are kept as they are, so consecutive chunks
 * join without a step. 16.16 fixed point: exact enough for a ratio within a
 * few percent of 1 and chunks of a few thousand frames. */
static void ae_squeeze(const int16_t *in, int in_frames,
                          int16_t *out, int out_frames, int channels) {
    if (out_frames <= 1 || in_frames <= 1) {
        for (int c = 0; c < channels && out_frames > 0; c++) out[c] = in[c];
        return;
    }
    const int64_t step = ((int64_t)(in_frames - 1) << 16) / (out_frames - 1);
    for (int i = 0; i < out_frames; i++) {
        int64_t p = (int64_t)i * step;
        int idx = (int)(p >> 16);
        int frac = (int)(p & 0xFFFF);
        if (i == out_frames - 1 || idx >= in_frames - 1) { idx = in_frames - 1; frac = 0; }
        for (int c = 0; c < channels; c++) {
            int a = in[idx * channels + c];
            int b = (frac != 0) ? in[(idx + 1) * channels + c] : a;
            out[i * channels + c] = (int16_t)(a + (((b - a) * frac) >> 16));
        }
    }
}

static void set_error(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(g_last_error, sizeof(g_last_error), fmt, ap);
    va_end(ap);
    fprintf(stderr, "[AudioEngine] %s\n", g_last_error);
}

/* ─────────────────────────────────────────────────────────────────────────────
 * Mic mixing ring buffer (platform-agnostic). Scritto dal thread di rete,
 * letto dal thread di cattura/invio audio. I campioni sono int16 interleaved.
 * ───────────────────────────────────────────────────────────────────────────*/

#define MIC_RING_CAP_SAMPLES (48000 * 2 * 2)
static int16_t g_mic_ring[MIC_RING_CAP_SAMPLES];
static volatile int   g_mic_ring_w  = 0;
static volatile int   g_mic_ring_r  = 0;
static volatile int   g_mic_enabled = 0;
static volatile float g_mic_volume  = 1.0f;

static int g_mute_render = 1;
static int g_channels_req = 2;

#if defined(_WIN32)
static SRWLOCK g_mic_srw = SRWLOCK_INIT;
static void mic_lock(void)   { AcquireSRWLockExclusive(&g_mic_srw); }
static void mic_unlock(void) { ReleaseSRWLockExclusive(&g_mic_srw); }
#else
static pthread_mutex_t g_mic_mx = PTHREAD_MUTEX_INITIALIZER;
static void mic_lock(void)   { pthread_mutex_lock(&g_mic_mx); }
static void mic_unlock(void) { pthread_mutex_unlock(&g_mic_mx); }
#endif

static void mic_ring_reset(void) {
    mic_lock();
    g_mic_ring_w = 0;
    g_mic_ring_r = 0;
    mic_unlock();
}

static void mic_ring_push(const int16_t *samples, int count) {
    if (count <= 0 || !samples) return;
    mic_lock();
    int w = g_mic_ring_w;
    int r = g_mic_ring_r;

    int in_buffer = (w - r + MIC_RING_CAP_SAMPLES) % MIC_RING_CAP_SAMPLES;
    int max_latency = 24000;

    if (in_buffer + count > max_latency) {
        r = (w + count - max_latency + MIC_RING_CAP_SAMPLES) % MIC_RING_CAP_SAMPLES;
        r = r & ~1;
    }

    for (int i = 0; i < count; i++) {
        g_mic_ring[w] = samples[i];
        w = (w + 1) % MIC_RING_CAP_SAMPLES;
    }
    g_mic_ring_w = w;
    g_mic_ring_r = r;
    mic_unlock();
}

static int mic_ring_pop(int16_t *out, int count) {
    mic_lock();
    int w = g_mic_ring_w;
    int r = g_mic_ring_r;
    int available = (w - r + MIC_RING_CAP_SAMPLES) % MIC_RING_CAP_SAMPLES;
    int to_copy = (count < available) ? count : available;

    to_copy -= to_copy % 2;

    for (int i = 0; i < to_copy; i++) {
        out[i] = g_mic_ring[r];
        r = (r + 1) % MIC_RING_CAP_SAMPLES;
    }
    g_mic_ring_r = r;
    mic_unlock();
    return to_copy;
}

static void mic_mix_into(int16_t *out, int num_shorts) {
    if (!g_mic_enabled || num_shorts <= 0 || !out) return;
    int16_t stack_buf[4096];
    int16_t *buf = stack_buf;
    int16_t *heap = NULL;
    const int stack_cap = (int)(sizeof(stack_buf) / sizeof(int16_t));
    if (num_shorts > stack_cap) {
        heap = (int16_t *)malloc((size_t)num_shorts * sizeof(int16_t));
        if (!heap) return;
        buf = heap;
    }
    int got = mic_ring_pop(buf, num_shorts);
    if (got > 0) {
        float vol = g_mic_volume;
        for (int i = 0; i < got; i++) {
            int32_t m = (int32_t)((float)buf[i] * vol);
            int32_t s = (int32_t)out[i] + m;
            if (s >  32767) s =  32767;
            if (s < -32768) s = -32768;
            out[i] = (int16_t)s;
        }
    }
    if (heap) free(heap);
}

/* ═══════════════════════════════════════════════════════════════════════════
 *  WINDOWS — WASAPI Loopback
 * ═══════════════════════════════════════════════════════════════════════════*/
#if defined(_WIN32)

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#define COBJMACROS
#include <windows.h>
#include <mmdeviceapi.h>
#include <audioclient.h>
#include <endpointvolume.h>
#include <mmreg.h>
#include <ksmedia.h>
#include <propidl.h>
#include <functiondiscoverykeys_devpkey.h>
#include <stdarg.h>

/*
 * PKEY_Device_FriendlyName (functiondiscoverykeys_devpkey.h), defined here as
 * CLSID_MMDeviceEnumerator is: MSVC finds it in its libraries, MinGW-w64 has
 * none that holds it, and the DLL would not link. Same value as the header.
 */
static const PROPERTYKEY PKEY_Device_FriendlyName_local =
    {{0xA45C254E,0xDF1C,0x4EFD,{0x80,0x20,0x67,0xD1,0x46,0xA8,0x50,0xE0}}, 14};

static const CLSID CLSID_MMDeviceEnumerator_local =
    {0xBCDE0395,0xE52F,0x467C,{0x8E,0x3D,0xC4,0x57,0x92,0x91,0x69,0x2E}};
static const IID IID_IMMDeviceEnumerator_local =
    {0xA95664D2,0x9614,0x4F35,{0xA7,0x46,0xDE,0x8D,0xB6,0x36,0x17,0xE6}};
static const IID IID_IAudioClient_local =
    {0x1CB9AD4C,0xDBFA,0x4c32,{0xB1,0x78,0xC2,0xF5,0x68,0xA7,0x03,0xB2}};
static const IID IID_IAudioCaptureClient_local =
    {0xC8ADBD64,0xE71E,0x48a0,{0xA4,0xDE,0x18,0x5C,0x39,0x5C,0xD3,0x17}};
static const IID IID_IAudioEndpointVolume_local =
    {0x5CDF2C82,0x841E,0x4546,{0x97,0x22,0x0C,0xF7,0x40,0x78,0x22,0x9A}};

static IMMDeviceEnumerator  *g_enumerator    = NULL;
static IMMDevice            *g_device        = NULL;
static IAudioClient         *g_audio_client  = NULL;
static IAudioCaptureClient  *g_capture_client = NULL;
static WAVEFORMATEX         *g_mix_format    = NULL;

static int                   g_initialized   = 0;
static int                   g_rate_req      = 48000;
static int                   g_src_is_float  = 0;
static int                   g_src_channels  = 2;
static int                   g_src_rate      = 48000;
static int                   g_src_bps       = 16;

static volatile int          g_stopping      = 0;
static volatile int          g_reading       = 0;

static float                 g_resample_phase[8] = {0};
static int16_t               g_prev_sample[8] = {0};
static double                g_resample_pos  = 0.0;

static int16_t*              g_src_accum = NULL;
static int                   g_src_accum_cap = 0;
static int                   g_src_accum_len = 0;

static int16_t*              g_pending = NULL;
static int                   g_pending_cap = 0;
static int                   g_pending_len = 0;
static long long             g_frames_captured = 0;
static long long             g_frames_delivered = 0;
static long long             g_frames_dropped = 0;

static int pending_reserve(int frames) {
    if (frames <= g_pending_cap) return 1;
    int new_cap = (g_pending_cap > 0) ? g_pending_cap : 4096;
    while (new_cap < frames) new_cap *= 2;
    int16_t *nb = (int16_t *)realloc(g_pending, (size_t)new_cap * 2 * sizeof(int16_t));
    if (!nb) return 0;
    g_pending = nb;
    g_pending_cap = new_cap;
    return 1;
}

static void pending_trim(int max_frames) {
    if (g_pending_len <= max_frames) return;
    int excess = g_pending_len - max_frames;
    memmove(g_pending, g_pending + (size_t)excess * 2,
            (size_t)(g_pending_len - excess) * 2 * sizeof(int16_t));
    g_pending_len -= excess;
    g_frames_dropped += excess;
    AE_LOG("[AE] pending overflow: scartati %d frame, coda limitata a %d\n", excess, max_frames);
}

static IAudioEndpointVolume *g_endpoint_volume = NULL;
static BOOL                  g_prev_mute_state = FALSE;
static int                   g_had_prev_mute_state = 0;
static int                   g_did_mute_endpoint = 0;
static volatile LONG         g_atexit_registered = 0;
static volatile LONG         g_safety_net_ran = 0;

/* -- Endpoint mute bookkeeping -----------------------------------------------
 * The render endpoint is muted while streaming so the audio is not heard
 * twice. Two problems with that (GitHub issue #35):
 *
 * 1. On some devices (reported with Realtek on the generic Microsoft driver,
 *    and in VMs) a muted endpoint also silences the loopback capture, so the
 *    stream goes silent. This is detected at runtime by a short probe and
 *    remembered per device, so the endpoint is not muted there again.
 * 2. If the process dies before restoring, Windows keeps the endpoint muted
 *    across reboots and the next start took that mute for the user's own and
 *    never undid it. A marker records which endpoint WFAS muted, so the
 *    leftover is recognized and restored.
 *
 * Both live under HKCU, which is per user and needs no elevation. */
#define AE_REG_KEY        L"Software\\WiFiAudioStreaming\\AudioEngine"
#define AE_REG_NOMUTE_KEY L"Software\\WiFiAudioStreaming\\AudioEngine\\MuteSilencesLoopback"
#define AE_REG_MARKER     L"MutedEndpoint"

static wchar_t g_mute_dev_id[512];

/* Mute probe: when the stream has been silent for a while with the endpoint
 * muted, unmute briefly. Sound that appears only while unmuted, and stops again
 * once re-muted, means the mute silences the loopback on this device. */
enum { MP_IDLE = 0, MP_UNMUTED = 1, MP_REMUTED = 2 };
#define MP_FIRST_WAIT_MS 3000ULL
#define MP_MAX_WAIT_MS   30000ULL
#define MP_WINDOW_MS     500ULL
/* Audio captured before a mute change can still be queued: ignore it. */
#define MP_GRACE_MS      150ULL

static int       g_mp_state      = MP_IDLE;
static ULONGLONG g_mp_t0         = 0;
static ULONGLONG g_mp_last_sound = 0;
static ULONGLONG g_mp_wait_ms    = MP_FIRST_WAIT_MS;

static int reg_read_str(const wchar_t *subkey, const wchar_t *name, wchar_t *out, DWORD out_chars) {
    DWORD bytes = out_chars * (DWORD)sizeof(wchar_t);
    out[0] = L'\0';
    return RegGetValueW(HKEY_CURRENT_USER, subkey, name, RRF_RT_REG_SZ,
                        NULL, out, &bytes) == ERROR_SUCCESS;
}

static void reg_write_value(const wchar_t *subkey, const wchar_t *name, DWORD type,
                            const void *data, DWORD bytes) {
    HKEY key = NULL;
    if (RegCreateKeyExW(HKEY_CURRENT_USER, subkey, 0, NULL, 0, KEY_SET_VALUE,
                        NULL, &key, NULL) != ERROR_SUCCESS) return;
    RegSetValueExW(key, name, 0, type, (const BYTE *)data, bytes);
    RegCloseKey(key);
}

static void reg_delete_value(const wchar_t *subkey, const wchar_t *name) {
    HKEY key = NULL;
    if (RegOpenKeyExW(HKEY_CURRENT_USER, subkey, 0, KEY_SET_VALUE, &key) != ERROR_SUCCESS) return;
    RegDeleteValueW(key, name);
    RegCloseKey(key);
}

static int marker_is(const wchar_t *dev_id) {
    wchar_t marker[512];
    return dev_id[0] && reg_read_str(AE_REG_KEY, AE_REG_MARKER, marker, 512)
           && wcscmp(marker, dev_id) == 0;
}

static void marker_set(const wchar_t *dev_id) {
    if (!dev_id[0]) return;
    reg_write_value(AE_REG_KEY, AE_REG_MARKER, REG_SZ, dev_id,
                    (DWORD)((wcslen(dev_id) + 1) * sizeof(wchar_t)));
}

static void marker_clear(void) {
    reg_delete_value(AE_REG_KEY, AE_REG_MARKER);
}

static int mute_silences_loopback(const wchar_t *dev_id) {
    DWORD v = 0, bytes = sizeof(v);
    return dev_id[0] && RegGetValueW(HKEY_CURRENT_USER, AE_REG_NOMUTE_KEY, dev_id,
                                     RRF_RT_REG_DWORD, NULL, &v, &bytes) == ERROR_SUCCESS
           && v != 0;
}

static void remember_mute_silences_loopback(const wchar_t *dev_id) {
    DWORD one = 1;
    if (dev_id[0]) reg_write_value(AE_REG_NOMUTE_KEY, dev_id, REG_DWORD, &one, sizeof(one));
}

static int16_t float_to_s16(float f) {
    int32_t v = (int32_t)(f * 32768.0f);
    if (v >  32767) v =  32767;
    if (v < -32768) v = -32768;
    return (int16_t)v;
}

static void wasapi_stop(void);
static void win_timer_1ms(int on);

static int is_virtual_device(const wchar_t *name) {
    static const wchar_t *keywords[] = {
        L"CABLE", L"VB-Audio", L"VB-CABLE", L"Voicemeeter",
        L"BlackHole", L"Virtual", L"Null", NULL
    };
    if (!name) return 0;
    for (int i = 0; keywords[i]; i++) {
        if (wcsstr(name, keywords[i])) return 1;
    }
    return 0;
}

/* The output chosen by the user (its endpoint id), empty = automatic. */
static wchar_t g_capture_id[512];

/* The chosen output, or NULL: never another one in its place. Looked up among
 * the outputs in use, so an id that names a microphone is not found either. */
static IMMDevice *find_capture_device(IMMDeviceEnumerator *enumerator, const wchar_t *id) {
    IMMDeviceCollection *collection = NULL;
    IMMDevice *found = NULL;
    HRESULT hr = IMMDeviceEnumerator_EnumAudioEndpoints(
        enumerator, eRender, DEVICE_STATE_ACTIVE, &collection);
    if (FAILED(hr) || !collection) return NULL;
    UINT count = 0;
    IMMDeviceCollection_GetCount(collection, &count);
    for (UINT i = 0; i < count && !found; i++) {
        IMMDevice *dev = NULL;
        wchar_t *dev_id = NULL;
        if (FAILED(IMMDeviceCollection_Item(collection, i, &dev)) || !dev) continue;
        if (SUCCEEDED(IMMDevice_GetId(dev, &dev_id)) && dev_id && wcscmp(dev_id, id) == 0) found = dev;
        else IUnknown_Release((IUnknown *)dev);
        if (dev_id) CoTaskMemFree(dev_id);
    }
    IUnknown_Release((IUnknown *)collection);
    return found;
}

/* Older MinGW headers omit the Windows 8 power subscription declarations. */
#ifdef __MINGW32__
typedef struct {
    ULONG (CALLBACK *Callback)(PVOID, ULONG, PVOID);
    PVOID Context;
} AE_POWER_SUBSCRIPTION;
DWORD WINAPI PowerRegisterSuspendResumeNotification(DWORD, HANDLE, HANDLE *);
DWORD WINAPI PowerUnregisterSuspendResumeNotification(HANDLE);
#ifndef DEVICE_NOTIFY_CALLBACK
#define DEVICE_NOTIFY_CALLBACK 2
#endif
#else
#include <powrprof.h>
typedef DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS AE_POWER_SUBSCRIPTION;
#endif

static HANDLE g_power_handle;
static volatile LONG g_resumed;
static LPWSTR g_default_id;
static ULONGLONG g_next_check;

/* No COM, JNI or teardown on the system callback thread. Automatic resume
 * precedes the optional user-present notification. Only consume the former. */
static ULONG CALLBACK capture_power_event(PVOID context, ULONG event, PVOID setting) {
    (void)context; (void)setting;
    if (event == PBT_APMRESUMEAUTOMATIC) InterlockedExchange(&g_resumed, 1);
    return ERROR_SUCCESS;
}
static AE_POWER_SUBSCRIPTION g_subscription = {capture_power_event, NULL};

static void stop_capture_monitor(void) {
    if (g_power_handle) {
        PowerUnregisterSuspendResumeNotification(g_power_handle);
        g_power_handle = NULL;
    }
    CoTaskMemFree(g_default_id);
    g_default_id = NULL;
}

/* A fallback endpoint can open before the normal output returns after wake.
 * Compare defaults, not selected vs default (virtual outputs may be skipped). */
static int capture_changed(void) {
    if (InterlockedExchange(&g_resumed, 0)) {
        set_error("Windows automatic resume");
        return 1;
    }
    ULONGLONG now = GetTickCount64();
    if (now < g_next_check) return 0;
    g_next_check = now + 2000;
    DWORD state = 0;
    HRESULT hr = IMMDevice_GetState(g_device, &state);
    if (FAILED(hr) || !(state & DEVICE_STATE_ACTIVE)) {
        set_error("Render endpoint inactive: 0x%08lX state=%lu", hr, state);
        return 1;
    }
    if (g_capture_id[0]) return 0; /* An explicit output never follows the default. */
    IMMDevice *device = NULL;
    LPWSTR id = NULL;
    hr = IMMDeviceEnumerator_GetDefaultAudioEndpoint(g_enumerator, eRender, eConsole, &device);
    if (SUCCEEDED(hr) && device) {
        IMMDevice_GetId(device, &id);
        IMMDevice_Release(device);
    }
    int changed = id && (!g_default_id || wcscmp(id, g_default_id) != 0);
    CoTaskMemFree(id);
    if (changed) set_error("Default render endpoint changed");
    return changed;
}

static IMMDevice *pick_best_render_device(IMMDeviceEnumerator *enumerator) {
    IMMDevice *default_dev    = NULL;
    IMMDevice *best_real_dev  = NULL;

    IMMDeviceEnumerator_GetDefaultAudioEndpoint(enumerator, eRender, eConsole, &default_dev);

    if (default_dev) IMMDevice_GetId(default_dev, &g_default_id);
    const wchar_t *default_id = g_default_id;

    IMMDeviceCollection *collection = NULL;
    HRESULT hr = IMMDeviceEnumerator_EnumAudioEndpoints(
        enumerator, eRender, DEVICE_STATE_ACTIVE, &collection);
    if (FAILED(hr) || !collection) {
        return default_dev;
    }

    UINT count = 0;
    IMMDeviceCollection_GetCount(collection, &count);

    int default_is_virtual = 0;

    for (UINT i = 0; i < count; i++) {
        IMMDevice *dev = NULL;
        if (FAILED(IMMDeviceCollection_Item(collection, i, &dev)) || !dev) continue;

        IPropertyStore *props = NULL;
        PROPVARIANT pv;
        PropVariantInit(&pv);
        const wchar_t *name = NULL;

        if (SUCCEEDED(IMMDevice_OpenPropertyStore(dev, STGM_READ, &props)) && props) {
            if (SUCCEEDED(IPropertyStore_GetValue(props, &PKEY_Device_FriendlyName_local, &pv))
                && pv.vt == VT_LPWSTR) {
                name = pv.pwszVal;
            }
        }

        int is_virt = is_virtual_device(name);

        wchar_t *dev_id = NULL;
        IMMDevice_GetId(dev, &dev_id);
        int is_default = (default_id && dev_id && wcscmp(default_id, dev_id) == 0);
        if (dev_id) CoTaskMemFree(dev_id);

        AE_LOG("[AudioEngine] Device[%u]: %S virtual=%d default=%d\n",
                i, name ? name : L"(unknown)", is_virt, is_default);

        PropVariantClear(&pv);
        if (props) IUnknown_Release((IUnknown *)props);

        if (is_default && is_virt) default_is_virtual = 1;

        if (!is_virt) {
            if (is_default) {
                if (best_real_dev) IUnknown_Release((IUnknown *)best_real_dev);
                best_real_dev = dev;
            } else if (!best_real_dev) {
                best_real_dev = dev;
            } else {
                IUnknown_Release((IUnknown *)dev);
            }
        } else {
            IUnknown_Release((IUnknown *)dev);
        }
    }

    IUnknown_Release((IUnknown *)collection);

    if (best_real_dev) {
        if (default_dev) IUnknown_Release((IUnknown *)default_dev);
        AE_LOG("[AudioEngine] Selected: real device for loopback.\n");
        return best_real_dev;
    }

    AE_LOG("[AudioEngine] Selected: %s default device.\n",
            default_is_virtual ? "virtual default (no real device found)" : "default");
    return default_dev;
}

static void safety_net_restore_mute(void) {
    if (InterlockedCompareExchange(&g_safety_net_ran, 1, 0) != 0) return;

    IAudioEndpointVolume *epv = g_endpoint_volume;
    if (!epv) return;

    if (g_did_mute_endpoint) {
        BOOL target = g_had_prev_mute_state ? g_prev_mute_state : FALSE;
        HRESULT hr = IAudioEndpointVolume_SetMute(epv, target, NULL);
        if (SUCCEEDED(hr)) {
            AE_LOG("[AudioEngine] Safety-net restored endpoint mute to %s.\n",
                    target ? "muted" : "unmuted");
        } else {
            fprintf(stderr, "[AudioEngine] Safety-net SetMute failed: 0x%08lX\n", hr);
        }
    }
}

static void atexit_safety_handler(void) {
    int had_mute = g_did_mute_endpoint && g_endpoint_volume && !g_safety_net_ran;
    safety_net_restore_mute();
    /* Registry calls are safe here, unlike in DllMain: drop the marker once
     * the endpoint has been given back. */
    if (had_mute) marker_clear();
    if (g_endpoint_volume) {
        IUnknown_Release((IUnknown *)g_endpoint_volume);
        g_endpoint_volume = NULL;
    }
}

static void mute_probe_reset(void) {
    g_mp_state      = MP_IDLE;
    g_mp_last_sound = GetTickCount64();
    g_mp_wait_ms    = MP_FIRST_WAIT_MS;
}

static void register_safety_net(void) {
    g_safety_net_ran = 0;
    if (InterlockedCompareExchange(&g_atexit_registered, 1, 0) == 0) {
        atexit(atexit_safety_handler);
    }
}

static void mute_render_endpoint(IMMDevice *device) {
    if (!device) return;

    g_mute_dev_id[0] = L'\0';
    {
        wchar_t *id = NULL;
        if (SUCCEEDED(IMMDevice_GetId(device, &id)) && id) {
            wcsncpy(g_mute_dev_id, id, 511);
            g_mute_dev_id[511] = L'\0';
            CoTaskMemFree(id);
        }
    }

    HRESULT hr = IMMDevice_Activate(
        device,
        &IID_IAudioEndpointVolume_local,
        CLSCTX_ALL,
        NULL,
        (void **)&g_endpoint_volume);

    if (FAILED(hr) || !g_endpoint_volume) {
        fprintf(stderr, "[AudioEngine] Cannot activate IAudioEndpointVolume: 0x%08lX\n", hr);
        g_endpoint_volume = NULL;
        return;
    }

    BOOL prev = FALSE;
    hr = IAudioEndpointVolume_GetMute(g_endpoint_volume, &prev);
    if (SUCCEEDED(hr)) {
        g_prev_mute_state = prev;
        g_had_prev_mute_state = 1;
    } else {
        g_had_prev_mute_state = 0;
    }

    int leftover = marker_is(g_mute_dev_id);

    if (mute_silences_loopback(g_mute_dev_id)) {
        /* Muting would silence the capture on this device: leave it audible.
         * A mute left behind by an earlier run is given back now. */
        AE_LOG("[AudioEngine] Mute silences loopback on this device: not muting it.\n");
        if (leftover && g_had_prev_mute_state && prev) {
            IAudioEndpointVolume_SetMute(g_endpoint_volume, FALSE, NULL);
            AE_LOG("[AudioEngine] Restored a mute left by a previous run.\n");
        }
        if (leftover) marker_clear();
        g_did_mute_endpoint = 0;
        return;
    }

    if (g_had_prev_mute_state && prev) {
        if (leftover) {
            /* Muted by a previous run that died before restoring it: it is
             * ours, so it must be undone when this session stops. */
            AE_LOG("[AudioEngine] Endpoint muted by a previous run, taking it over.\n");
            g_prev_mute_state = FALSE;
            g_did_mute_endpoint = 1;
            mute_probe_reset();
            register_safety_net();
            return;
        }
        AE_LOG("[AudioEngine] Endpoint already muted, leaving as-is.\n");
        g_did_mute_endpoint = 0;
        return;
    }

    hr = IAudioEndpointVolume_SetMute(g_endpoint_volume, TRUE, NULL);
    if (SUCCEEDED(hr)) {
        g_did_mute_endpoint = 1;
        marker_set(g_mute_dev_id);
        mute_probe_reset();
        AE_LOG("[AudioEngine] Render endpoint muted to avoid double playback.\n");
        register_safety_net();
    } else {
        fprintf(stderr, "[AudioEngine] SetMute(TRUE) failed: 0x%08lX\n", hr);
        g_did_mute_endpoint = 0;
    }
}

static void restore_render_endpoint_mute(void) {
    if (!g_endpoint_volume) return;

    if (g_did_mute_endpoint) {
        /* Same target as the safety net: if the previous state could not be
         * read, give the endpoint back unmuted rather than leave it muted. */
        BOOL target = g_had_prev_mute_state ? g_prev_mute_state : FALSE;
        HRESULT hr = IAudioEndpointVolume_SetMute(g_endpoint_volume, target, NULL);
        if (SUCCEEDED(hr)) {
            marker_clear();
            AE_LOG("[AudioEngine] Endpoint mute restored to %s.\n",
                    target ? "muted" : "unmuted");
        } else {
            fprintf(stderr, "[AudioEngine] SetMute restore failed: 0x%08lX\n", hr);
        }
    }

    InterlockedExchange(&g_safety_net_ran, 1);

    IUnknown_Release((IUnknown *)g_endpoint_volume);
    g_endpoint_volume = NULL;
    g_did_mute_endpoint = 0;
    g_had_prev_mute_state = 0;
}

static int packet_has_sound(const BYTE *data, UINT32 frames, DWORD flags) {
    if (!data || (flags & AUDCLNT_BUFFERFLAGS_SILENT) || !g_mix_format) return 0;
    size_t bytes = (size_t)frames * g_mix_format->nBlockAlign;
    for (size_t i = 0; i < bytes; i++) {
        if (data[i] != 0) return 1;
    }
    return 0;
}

/* Called from the capture thread for every packet (heard = it carried sound)
 * and once per read with heard = 0, so the timers advance without packets. */
static void mute_probe_step(int heard) {
    if (!g_did_mute_endpoint || !g_endpoint_volume) return;
    ULONGLONG now = GetTickCount64();

    switch (g_mp_state) {
    case MP_IDLE:
        if (heard) {
            g_mp_last_sound = now;
            g_mp_wait_ms = MP_FIRST_WAIT_MS;
            return;
        }
        if (now - g_mp_last_sound < g_mp_wait_ms) return;
        if (SUCCEEDED(IAudioEndpointVolume_SetMute(g_endpoint_volume, FALSE, NULL))) {
            g_mp_state = MP_UNMUTED;
            g_mp_t0 = now;
            AE_LOG("[AudioEngine] Silent while muted: probing with the endpoint unmuted.\n");
        } else {
            g_mp_last_sound = now;
        }
        return;

    case MP_UNMUTED:
        if (heard && now - g_mp_t0 >= MP_GRACE_MS) {
            /* Sound appeared once unmuted: mute again and see if it stops. */
            IAudioEndpointVolume_SetMute(g_endpoint_volume, TRUE, NULL);
            g_mp_state = MP_REMUTED;
            g_mp_t0 = now;
            return;
        }
        if (now - g_mp_t0 >= MP_WINDOW_MS) {
            /* Silent even unmuted: nothing is playing. Back off and retry later. */
            IAudioEndpointVolume_SetMute(g_endpoint_volume, TRUE, NULL);
            g_mp_state = MP_IDLE;
            g_mp_last_sound = now;
            g_mp_wait_ms = (g_mp_wait_ms * 2 > MP_MAX_WAIT_MS) ? MP_MAX_WAIT_MS : g_mp_wait_ms * 2;
        }
        return;

    case MP_REMUTED:
        if (heard && now - g_mp_t0 >= MP_GRACE_MS) {
            /* Sound while muted: the loopback works here, the audio simply
             * started during the probe. Keep the mute. */
            mute_probe_reset();
            return;
        }
        if (now - g_mp_t0 >= MP_WINDOW_MS) {
            /* Sound only while unmuted: muting silences the loopback on this
             * device. Leave it unmuted for good and remember the device. */
            if (SUCCEEDED(IAudioEndpointVolume_SetMute(g_endpoint_volume, FALSE, NULL))) {
                g_did_mute_endpoint = 0;
                marker_clear();
                remember_mute_silences_loopback(g_mute_dev_id);
                AE_LOG("[AudioEngine] Mute silences loopback on this device: leaving it unmuted.\n");
            }
            g_mp_state = MP_IDLE;
        }
        return;
    }
}

BOOL WINAPI DllMain(HINSTANCE hinst, DWORD reason, LPVOID reserved) {
    (void)hinst;
    (void)reserved;
    if (reason == DLL_PROCESS_DETACH) {
        safety_net_restore_mute();
    }
    return TRUE;
}

/* A start that failed half way gives everything back: above all the mute, which
 * wasapi_stop leaves alone because the engine never started. */
static jboolean wasapi_start_failed(void) {
    stop_capture_monitor();
    if (g_capture_client) { IUnknown_Release((IUnknown *)g_capture_client); g_capture_client = NULL; }
    if (g_mix_format)     { CoTaskMemFree(g_mix_format); g_mix_format = NULL; }
    if (g_audio_client)   { IUnknown_Release((IUnknown *)g_audio_client); g_audio_client = NULL; }
    restore_render_endpoint_mute();
    if (g_device)         { IUnknown_Release((IUnknown *)g_device); g_device = NULL; }
    if (g_enumerator)     { IUnknown_Release((IUnknown *)g_enumerator); g_enumerator = NULL; }
    CoUninitialize();
    return JNI_FALSE;
}

static jboolean wasapi_start(int sample_rate, int channels) {
    if (g_initialized) {
        wasapi_stop();
    }

    g_stopping = 0;
    HRESULT hr;

    hr = CoInitializeEx(NULL, COINIT_MULTITHREADED);
    if (FAILED(hr)) { set_error("Capture CoInitializeEx: 0x%08lX", hr); return JNI_FALSE; }

    InterlockedExchange(&g_resumed, 0);
    DWORD status = PowerRegisterSuspendResumeNotification(
        DEVICE_NOTIFY_CALLBACK, &g_subscription, &g_power_handle);
    if (status != ERROR_SUCCESS) {
        g_power_handle = NULL;
        fprintf(stderr, "[WASAPI] Cannot subscribe to resume (%lu), monitoring endpoints only\n", status);
    }

    hr = CoCreateInstance(&CLSID_MMDeviceEnumerator_local, NULL, CLSCTX_ALL,
                          &IID_IMMDeviceEnumerator_local, (void **)&g_enumerator);
    if (FAILED(hr)) { set_error("CoCreateInstance enumerator failed: 0x%08lX", hr); return wasapi_start_failed(); }

    if (g_capture_id[0]) {
        g_device = find_capture_device(g_enumerator, g_capture_id);
        if (!g_device) { set_error("The chosen output is not connected"); return wasapi_start_failed(); }
        AE_LOG("[AudioEngine] Selected: the output chosen by the user.\n");
    } else {
        g_device = pick_best_render_device(g_enumerator);
        if (!g_device) { set_error("No render device found"); return wasapi_start_failed(); }
    }

    if (g_mute_render) mute_render_endpoint(g_device);

    hr = IMMDevice_Activate(g_device, &IID_IAudioClient_local, CLSCTX_ALL, NULL, (void **)&g_audio_client);
    if (FAILED(hr)) { set_error("IMMDevice_Activate failed: 0x%08lX", hr); return wasapi_start_failed(); }

    hr = IAudioClient_GetMixFormat(g_audio_client, &g_mix_format);
    if (FAILED(hr)) { set_error("GetMixFormat failed: 0x%08lX", hr); return wasapi_start_failed(); }

    if (g_mix_format->wFormatTag == WAVE_FORMAT_EXTENSIBLE) {
        WAVEFORMATEXTENSIBLE *ext = (WAVEFORMATEXTENSIBLE *)g_mix_format;
        g_src_is_float = IsEqualGUID(&ext->SubFormat, &KSDATAFORMAT_SUBTYPE_IEEE_FLOAT);
    } else {
        g_src_is_float = (g_mix_format->wFormatTag == WAVE_FORMAT_IEEE_FLOAT);
    }

    g_src_channels = g_mix_format->nChannels;
    g_src_rate     = (int)g_mix_format->nSamplesPerSec;
    g_src_bps      = g_mix_format->wBitsPerSample;

    AE_LOG("[AudioEngine/WASAPI] Loopback on device: %d ch, %d Hz, %d bps, float=%d\n",
            g_src_channels, g_src_rate, g_src_bps, g_src_is_float);

    hr = IAudioClient_Initialize(g_audio_client, AUDCLNT_SHAREMODE_SHARED,
                                 AUDCLNT_STREAMFLAGS_LOOPBACK, 2000000, 0, g_mix_format, NULL);
    if (FAILED(hr)) { set_error("IAudioClient_Initialize failed: 0x%08lX", hr); return wasapi_start_failed(); }

    hr = IAudioClient_GetService(g_audio_client, &IID_IAudioCaptureClient_local, (void **)&g_capture_client);
    if (FAILED(hr)) { set_error("GetService CaptureClient failed: 0x%08lX", hr); return wasapi_start_failed(); }

    hr = IAudioClient_Start(g_audio_client);
    if (FAILED(hr)) { set_error("IAudioClient_Start failed: 0x%08lX", hr); return wasapi_start_failed(); }

    g_channels_req = channels;
    g_rate_req     = sample_rate;
    g_resample_pos = 0.0;
    for (int i = 0; i < 8; i++) g_prev_sample[i] = 0;
    g_src_accum_len = 0;
    g_pending_len = 0;
    g_frames_captured = 0;
    g_frames_delivered = 0;
    g_frames_dropped = 0;

    /* 1 ms Sleep while the stream runs (see win_timer_1ms). */
    g_next_check = GetTickCount64() + 2000;
    LPWSTR selected = NULL;
    IMMDevice_GetId(g_device, &selected);
    AE_LOG("[WASAPI] opened %ls (%s), resume notifications %s\n",
           selected ? selected : L"?", g_capture_id[0] ? "selected" : "automatic",
           g_power_handle ? "armed" : "unavailable");
    CoTaskMemFree(selected);
    win_timer_1ms(1);
    g_initialized = 1;
    return JNI_TRUE;
}

static int16_t fetch_frame_ch(BYTE *pData, UINT32 frame_idx, int ch, DWORD flags) {
    if (!pData || (flags & AUDCLNT_BUFFERFLAGS_SILENT)) return 0;
    int src_ch = (ch < g_src_channels) ? ch : (g_src_channels - 1);

    if (g_src_is_float) {
        float *fp = (float *)pData + frame_idx * g_src_channels;
        return float_to_s16(fp[src_ch]);
    } else {
        if (g_src_bps == 16) {
            int16_t *sp = (int16_t *)pData + frame_idx * g_src_channels;
            return sp[src_ch];
        } else if (g_src_bps == 32) {
            int32_t *sp = (int32_t *)pData + frame_idx * g_src_channels;
            int32_t s = sp[src_ch];
            return (int16_t)((s < 0 ? -((-s) >> 16) : (s >> 16)));
        } else if (g_src_bps == 24) {
            BYTE *p = pData + (frame_idx * g_src_channels + src_ch) * 3;
            int32_t v = (p[0] << 8) | (p[1] << 16) | (p[2] << 24);
            return (int16_t)(v >> 16);
        }
    }
    return 0;
}

/* -- Scheduling under load ----------------------------------------------------
 * Two things a heavy game made audible:
 *  - Sleep(1) sleeps a whole timer tick, about 15.6 ms, unless the process asks
 *    for 1 ms with timeBeginPeriod: the reads came back in bursts.
 *  - The reading thread had normal priority. MMCSS "Pro Audio" (avrt.dll) is
 *    what Windows gives audio threads; it is taken by the thread that reads
 *    and given back when that thread sees the stream stop.
 * Both are loaded at run time, so nothing new is linked. */
#if defined(_MSC_VER)
#define AE_TLS __declspec(thread)
#else
#define AE_TLS __thread
#endif
typedef UINT (WINAPI *ae_time_period_fn)(UINT);
typedef HANDLE (WINAPI *ae_av_set_fn)(LPCWSTR, LPDWORD);
typedef BOOL (WINAPI *ae_av_revert_fn)(HANDLE);
static HMODULE         g_winmm        = NULL;
static ae_time_period_fn fn_time_end_period = NULL;
static int             g_timer_1ms    = 0;
static HMODULE         g_avrt         = NULL;
static ae_av_set_fn    fn_av_set      = NULL;
static ae_av_revert_fn fn_av_revert   = NULL;
static AE_TLS HANDLE   t_mmcss        = NULL;

static void win_timer_1ms(int on) {
    if (on && !g_timer_1ms) {
        if (!g_winmm) g_winmm = LoadLibraryA("winmm.dll");
        if (!g_winmm) return;
        ae_time_period_fn begin = (ae_time_period_fn)(void *)GetProcAddress(g_winmm, "timeBeginPeriod");
        fn_time_end_period = (ae_time_period_fn)(void *)GetProcAddress(g_winmm, "timeEndPeriod");
        if (begin && fn_time_end_period && begin(1) == 0) g_timer_1ms = 1;
    } else if (!on && g_timer_1ms) {
        if (fn_time_end_period) fn_time_end_period(1);
        g_timer_1ms = 0;
    }
}

static void win_mmcss_enter(void) {
    if (t_mmcss) return;
    if (!g_avrt) {
        g_avrt = LoadLibraryA("avrt.dll");
        if (!g_avrt) return;
        fn_av_set    = (ae_av_set_fn)(void *)GetProcAddress(g_avrt, "AvSetMmThreadCharacteristicsW");
        fn_av_revert = (ae_av_revert_fn)(void *)GetProcAddress(g_avrt, "AvRevertMmThreadCharacteristics");
    }
    if (!fn_av_set || !fn_av_revert) return;
    DWORD task = 0;
    t_mmcss = fn_av_set(L"Pro Audio", &task);
    if (t_mmcss) AE_LOG("[AudioEngine/WASAPI] capture thread in MMCSS Pro Audio\n");
}

static void win_mmcss_leave(void) {
    if (t_mmcss && fn_av_revert) fn_av_revert(t_mmcss);
    t_mmcss = NULL;
}

static jint wasapi_read_raw(int16_t *out, int num_stereo_samples) {
    g_reading = 1;
#if defined(_MSC_VER)
    MemoryBarrier();
#else
    __sync_synchronize();
#endif
    if (!g_initialized || g_stopping || !g_capture_client) {
        g_reading = 0;
        win_mmcss_leave();
        if (g_stopping) return 0;
        set_error("Loopback session is closed");
        return -1;
    }
    if (capture_changed()) {
        g_reading = 0;
        return -1;
    }
    win_mmcss_enter();

    HRESULT hr;
    int written = 0;
    int tgt_ch = g_channels_req;
    double ratio = (double)g_src_rate / (double)g_rate_req;
    int need_resample = (g_src_rate != g_rate_req);

    int wait_count = 0;
    /* Stop queues behind this poll on the owner thread. Bound idle waits. */
    const ULONGLONG deadline = GetTickCount64() + 20;
    int failed = 0;

    mute_probe_step(0);

    if (g_pending_len > 0 && num_stereo_samples > 0) {
        int take = (g_pending_len < num_stereo_samples) ? g_pending_len : num_stereo_samples;
        memcpy(out, g_pending, (size_t)take * 2 * sizeof(int16_t));
        written = take;
        int rem = g_pending_len - take;
        if (rem > 0) {
            memmove(g_pending, g_pending + (size_t)take * 2,
                    (size_t)rem * 2 * sizeof(int16_t));
        }
        g_pending_len = rem;
    }

    while (written < num_stereo_samples && !g_stopping) {
        UINT32 packet_size = 0;
        hr = IAudioCaptureClient_GetNextPacketSize(g_capture_client, &packet_size);
        if (FAILED(hr)) {
            /* E.g. AUDCLNT_E_DEVICE_INVALIDATED: the stream will not recover.
             * Report it instead of returning silence forever. */
            set_error("Loopback capture failed (GetNextPacketSize): 0x%08lX", hr);
            failed = 1;
            break;
        }

        if (packet_size == 0) {
            if (GetTickCount64() >= deadline) break;
            Sleep(1);
            wait_count++;
            if ((wait_count % 50) == 0) mute_probe_step(0);
            continue;
        }
        wait_count = 0;

        BYTE  *pData       = NULL;
        UINT32 frames_available = 0;
        DWORD  flags       = 0;

        hr = IAudioCaptureClient_GetBuffer(g_capture_client, &pData, &frames_available, &flags, NULL, NULL);
        if (FAILED(hr)) {
            set_error("Loopback capture failed (GetBuffer): 0x%08lX", hr);
            failed = 1;
            break;
        }
        if (hr == AUDCLNT_S_BUFFER_EMPTY) break;
        if (g_did_mute_endpoint) mute_probe_step(packet_has_sound(pData, frames_available, flags));

        if (!need_resample) {
            UINT32 f;
            for (f = 0; f < frames_available && written < num_stereo_samples; f++) {
                int16_t l = fetch_frame_ch(pData, f, 0, flags);
                int16_t r = (tgt_ch >= 2) ? fetch_frame_ch(pData, f, 1, flags) : l;
                out[written * 2]     = l;
                out[written * 2 + 1] = (tgt_ch >= 2) ? r : l;
                written++;
            }
            if (f < frames_available) {
                int extra = (int)(frames_available - f);
                if (pending_reserve(g_pending_len + extra)) {
                    UINT32 k;
                    for (k = f; k < frames_available; k++) {
                        int16_t l = fetch_frame_ch(pData, k, 0, flags);
                        int16_t r = (tgt_ch >= 2) ? fetch_frame_ch(pData, k, 1, flags) : l;
                        g_pending[(size_t)g_pending_len * 2]     = l;
                        g_pending[(size_t)g_pending_len * 2 + 1] = r;
                        g_pending_len++;
                    }
                    pending_trim(g_rate_req > 0 ? g_rate_req : 48000);
                } else {
                    g_frames_dropped += extra;
                }
            }
        } else {
            int needed = g_src_accum_len + (int)frames_available;
            if (needed > g_src_accum_cap) {
                int new_cap = g_src_accum_cap > 0 ? g_src_accum_cap : 4096;
                while (new_cap < needed) new_cap *= 2;
                int16_t *new_buf = (int16_t *)realloc(g_src_accum, (size_t)new_cap * 2 * sizeof(int16_t));
                if (!new_buf) {
                    IAudioCaptureClient_ReleaseBuffer(g_capture_client, frames_available);
                    break;
                }
                g_src_accum = new_buf;
                g_src_accum_cap = new_cap;
            }

            for (UINT32 f = 0; f < frames_available; f++) {
                int16_t l = fetch_frame_ch(pData, f, 0, flags);
                int16_t r = (tgt_ch >= 2) ? fetch_frame_ch(pData, f, 1, flags) : l;
                g_src_accum[(g_src_accum_len + (int)f) * 2]     = l;
                g_src_accum[(g_src_accum_len + (int)f) * 2 + 1] = r;
            }
            g_src_accum_len += (int)frames_available;

            while (written < num_stereo_samples) {
                double idx_d = g_resample_pos;
                int idx = (int)idx_d;
                if (idx + 1 >= g_src_accum_len) break;

                double frac = idx_d - (double)idx;
                int16_t l0 = g_src_accum[idx * 2];
                int16_t r0 = g_src_accum[idx * 2 + 1];
                int16_t l1 = g_src_accum[(idx + 1) * 2];
                int16_t r1 = g_src_accum[(idx + 1) * 2 + 1];

                double lf = (double)l0 * (1.0 - frac) + (double)l1 * frac;
                double rf = (double)r0 * (1.0 - frac) + (double)r1 * frac;
                if (lf >  32767.0) lf =  32767.0; if (lf < -32768.0) lf = -32768.0;
                if (rf >  32767.0) rf =  32767.0; if (rf < -32768.0) rf = -32768.0;
                int16_t l = (int16_t)lf;
                int16_t r = (int16_t)rf;

                out[written * 2]     = l;
                out[written * 2 + 1] = r;
                written++;

                g_resample_pos += ratio;
            }

            int consumed = (int)g_resample_pos;
            if (consumed > 0 && consumed <= g_src_accum_len) {
                int remaining = g_src_accum_len - consumed;
                if (remaining > 0) {
                    memmove(g_src_accum, g_src_accum + consumed * 2, (size_t)remaining * 2 * sizeof(int16_t));
                }
                g_src_accum_len = remaining;
                g_resample_pos -= (double)consumed;
                if (g_resample_pos < 0.0) g_resample_pos = 0.0;
            }
        }

        g_frames_captured += (long long)frames_available;
        hr = IAudioCaptureClient_ReleaseBuffer(g_capture_client, frames_available);
        if (FAILED(hr)) {
            set_error("Loopback capture failed (ReleaseBuffer): 0x%08lX", hr);
            failed = 1;
            break;
        }
    }

    g_frames_delivered += (long long)written;
    if (g_debug && g_frames_delivered > 0 &&
        (g_frames_delivered / (g_rate_req > 0 ? g_rate_req : 48000)) !=
        ((g_frames_delivered - written) / (g_rate_req > 0 ? g_rate_req : 48000))) {
        AE_LOG("[AE] catturati=%lld consegnati=%lld in_coda=%d scartati=%lld\n",
               g_frames_captured, g_frames_delivered, g_pending_len, g_frames_dropped);
    }

    g_reading = 0;
    if (failed) return -1;
    return (jint)written;
}

/* -- Gradual backlog recovery ------------------------------------------------
 * After the reading thread was late (a heavy game), the audio it did not read
 * stays queued, in WASAPI's buffer and in g_pending, and was never dropped:
 * the latency stayed that much higher. Above WIN_DRAIN_START_MS of backlog,
 * each read now takes 1% more audio and resamples it (ae_squeeze): 17 cents
 * of pitch for a few seconds, no gap, until it is under WIN_DRAIN_STOP_MS. */
#define WIN_DRAIN_START_MS   40
#define WIN_DRAIN_STOP_MS    20
#define WIN_DRAIN_PERMILLE   10
static int      g_win_draining = 0;
static int16_t *g_win_scratch  = NULL;
static int      g_win_scratch_frames = 0;

/* Frames queued for us, at the requested rate. */
static int wasapi_backlog_frames(void) {
    int rate = g_rate_req > 0 ? g_rate_req : 48000;
    long long frames = (long long)g_pending_len;
    if (g_src_rate > 0) frames += (long long)g_src_accum_len * rate / g_src_rate;
    UINT32 pad = 0;
    if (g_audio_client && SUCCEEDED(IAudioClient_GetCurrentPadding(g_audio_client, &pad)) && g_src_rate > 0)
        frames += (long long)pad * rate / g_src_rate;
    return frames > 0x7FFFFFFF ? 0x7FFFFFFF : (int)frames;
}

static jint wasapi_read(int16_t *out, int num_stereo_samples) {
    if (!g_initialized || g_stopping || num_stereo_samples < 2)
        return wasapi_read_raw(out, num_stereo_samples);
    int rate = g_rate_req > 0 ? g_rate_req : 48000;
    int backlog = wasapi_backlog_frames();
    if (!g_win_draining && backlog > rate * WIN_DRAIN_START_MS / 1000) {
        g_win_draining = 1;
        AE_LOG("[AudioEngine/WASAPI] recupero %d ms di arretrato, gradualmente\n",
               backlog * 1000 / rate);
    } else if (g_win_draining && backlog < rate * WIN_DRAIN_STOP_MS / 1000) {
        g_win_draining = 0;
    }
    if (!g_win_draining) return wasapi_read_raw(out, num_stereo_samples);

    int k = num_stereo_samples * WIN_DRAIN_PERMILLE / 1000;
    if (k < 1) k = 1;
    int in_frames = num_stereo_samples + k;
    if (in_frames > g_win_scratch_frames) {
        int16_t *p = (int16_t *)realloc(g_win_scratch, (size_t)in_frames * 2 * sizeof(int16_t));
        if (!p) return wasapi_read_raw(out, num_stereo_samples);
        g_win_scratch = p;
        g_win_scratch_frames = in_frames;
    }
    jint got = wasapi_read_raw(g_win_scratch, in_frames);
    if (got == in_frames) {
        ae_squeeze(g_win_scratch, in_frames, out, num_stereo_samples, 2);
        return (jint)num_stereo_samples;
    }
    if (got <= 0) return got;
    /* Less than asked (the stream is stopping): hand it over as it is. */
    if (got > num_stereo_samples) got = num_stereo_samples;
    memcpy(out, g_win_scratch, (size_t)got * 2 * sizeof(int16_t));
    return got;
}

static void wasapi_stop(void) {
    if (!g_initialized) return;

    g_stopping = 1;
    stop_capture_monitor();
    win_mmcss_leave();
    win_timer_1ms(0);
    g_win_draining = 0;
    if (g_win_scratch) { free(g_win_scratch); g_win_scratch = NULL; g_win_scratch_frames = 0; }
    while (g_reading) { Sleep(1); }

    g_initialized = 0;
    if (g_audio_client)   IAudioClient_Stop(g_audio_client);
    while (g_reading) { Sleep(1); }

    if (g_pending)   { free(g_pending);   g_pending = NULL;   g_pending_cap = 0;   g_pending_len = 0; }
    if (g_src_accum) { free(g_src_accum); g_src_accum = NULL; g_src_accum_cap = 0; g_src_accum_len = 0; }

    IAudioCaptureClient *cap = g_capture_client; g_capture_client = NULL;
    if (cap) IUnknown_Release((IUnknown *)cap);
    if (g_mix_format)     { CoTaskMemFree(g_mix_format); g_mix_format = NULL; }
    if (g_audio_client)   { IUnknown_Release((IUnknown *)g_audio_client); g_audio_client = NULL; }
    restore_render_endpoint_mute();
    if (g_device)         { IUnknown_Release((IUnknown *)g_device); g_device = NULL; }
    if (g_enumerator)     { IUnknown_Release((IUnknown *)g_enumerator); g_enumerator = NULL; }
    CoUninitialize();

    g_stopping = 0;
}

#ifndef AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM
#define AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM 0x80000000
#endif
#ifndef AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY
#define AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY 0x08000000
#endif

static const IID IID_IAudioRenderClient_local =
    {0xF294ACFC,0x3146,0x4483,{0xA7,0xBF,0xAD,0xDC,0xA7,0xC2,0x60,0xE2}};

#define WS_RING_CAP (48000 * 2 * 4)

typedef struct {
    IMMDeviceEnumerator *enumerator;
    IMMDevice           *device;
    IAudioClient        *client;
    IAudioRenderClient  *render;
    HANDLE               event;
    HANDLE               worker;
    UINT32               buffer_frames;
    int                  sample_rate;
    int                  channels;
    int16_t             *ring;
    int                  ring_cap;
    volatile int         ring_w;
    volatile int         ring_r;
    SRWLOCK              ring_lock;
    volatile LONG        running;
    char                 device_name[256];
} wasapi_sink_t;

static wasapi_sink_t g_ws = {0};
static volatile LONG g_ws_com_inited = 0;

static int wasapi_sink_push(const int16_t *samples, int count) {
    if (!g_ws.ring || count <= 0) return 0;
    AcquireSRWLockExclusive(&g_ws.ring_lock);
    int w = g_ws.ring_w;
    int r = g_ws.ring_r;
    int pushed = 0;
    for (int i = 0; i < count; i++) {
        g_ws.ring[w] = samples[i];
        w = (w + 1) % g_ws.ring_cap;
        if (w == r) r = (r + 1) % g_ws.ring_cap;
        pushed++;
    }
    g_ws.ring_w = w;
    g_ws.ring_r = r;
    ReleaseSRWLockExclusive(&g_ws.ring_lock);
    return pushed;
}

static int wasapi_sink_pop(int16_t *out, int count) {
    if (!g_ws.ring || count <= 0) return 0;
    AcquireSRWLockExclusive(&g_ws.ring_lock);
    int w = g_ws.ring_w;
    int r = g_ws.ring_r;
    int avail = (w - r + g_ws.ring_cap) % g_ws.ring_cap;
    int n = (count < avail) ? count : avail;
    for (int i = 0; i < n; i++) {
        out[i] = g_ws.ring[r];
        r = (r + 1) % g_ws.ring_cap;
    }
    g_ws.ring_r = r;
    ReleaseSRWLockExclusive(&g_ws.ring_lock);
    return n;
}

static IMMDevice *wasapi_sink_find_device(IMMDeviceEnumerator *enumerator, const wchar_t *name_hint) {
    static const wchar_t *auto_keywords[] = {
        L"CABLE Input", L"CABLE-A Input", L"CABLE-B Input",
        L"VB-Audio", L"VoiceMeeter Input", L"Virtual",
        NULL
    };

    IMMDeviceCollection *collection = NULL;
    HRESULT hr = IMMDeviceEnumerator_EnumAudioEndpoints(
        enumerator, eRender, DEVICE_STATE_ACTIVE, &collection);
    if (FAILED(hr) || !collection) return NULL;

    UINT count = 0;
    IMMDeviceCollection_GetCount(collection, &count);

    IMMDevice *found = NULL;
    IMMDevice *auto_pick = NULL;
    int auto_rank = 0x7fffffff;

    int n_keywords = 0;
    while (auto_keywords[n_keywords]) n_keywords++;

    for (UINT i = 0; i < count; i++) {
        IMMDevice *dev = NULL;
        if (FAILED(IMMDeviceCollection_Item(collection, i, &dev)) || !dev) continue;

        IPropertyStore *props = NULL;
        PROPVARIANT pv;
        PropVariantInit(&pv);
        const wchar_t *fname = NULL;

        if (SUCCEEDED(IMMDevice_OpenPropertyStore(dev, STGM_READ, &props)) && props) {
            if (SUCCEEDED(IPropertyStore_GetValue(props, &PKEY_Device_FriendlyName_local, &pv)) && pv.vt == VT_LPWSTR) {
                fname = pv.pwszVal;
            }
        }

        int exact = 0;
        int matched = 0;
        if (name_hint && name_hint[0] != L'\0' && fname) {
            if (_wcsicmp(fname, name_hint) == 0) { exact = 1; matched = 1; }
            else if (wcsstr(fname, name_hint) != NULL) matched = 1;
        }

        int kw_rank = 0x7fffffff;
        if (fname) {
            for (int k = 0; k < n_keywords; k++) {
                if (wcsstr(fname, auto_keywords[k])) { kw_rank = k; break; }
            }
        }

        PropVariantClear(&pv);
        if (props) IUnknown_Release((IUnknown *)props);

        if (exact) {
            if (found) IUnknown_Release((IUnknown *)found);
            found = dev;
            break;
        } else if (matched) {
            if (found) IUnknown_Release((IUnknown *)found);
            found = dev;
        } else if (kw_rank < auto_rank) {
            if (auto_pick) IUnknown_Release((IUnknown *)auto_pick);
            auto_pick = dev;
            auto_rank = kw_rank;
        } else {
            IUnknown_Release((IUnknown *)dev);
        }
    }

    IUnknown_Release((IUnknown *)collection);

    if (found) {
        if (auto_pick) IUnknown_Release((IUnknown *)auto_pick);
        return found;
    }
    return auto_pick;
}

static DWORD WINAPI wasapi_sink_worker(LPVOID ptr) {
    (void)ptr;
    HRESULT hr_ci = CoInitializeEx(NULL, COINIT_MULTITHREADED);
    while (InterlockedOr(&g_ws.running, 0)) {
        DWORD wr = WaitForSingleObject(g_ws.event, 200);
        if (wr != WAIT_OBJECT_0) continue;
        if (!g_ws.client || !g_ws.render) continue;

        UINT32 padding = 0;
        if (FAILED(IAudioClient_GetCurrentPadding(g_ws.client, &padding))) continue;
        UINT32 avail_frames = (g_ws.buffer_frames > padding) ? (g_ws.buffer_frames - padding) : 0;
        if (avail_frames == 0) continue;

        BYTE *data = NULL;
        if (FAILED(IAudioRenderClient_GetBuffer(g_ws.render, avail_frames, &data)) || !data) continue;

        int need_shorts = (int)avail_frames * g_ws.channels;
        int16_t stack_buf[8192];
        int16_t *buf = stack_buf;
        int16_t *heap = NULL;
        if (need_shorts > (int)(sizeof(stack_buf) / sizeof(int16_t))) {
            heap = (int16_t *)malloc((size_t)need_shorts * sizeof(int16_t));
            if (!heap) {
                IAudioRenderClient_ReleaseBuffer(g_ws.render, avail_frames, AUDCLNT_BUFFERFLAGS_SILENT);
                continue;
            }
            buf = heap;
        }

        int got = wasapi_sink_pop(buf, need_shorts);
        if (got < need_shorts) {
            memset(buf + got, 0, (size_t)(need_shorts - got) * sizeof(int16_t));
        }
        memcpy(data, buf, (size_t)need_shorts * sizeof(int16_t));

        IAudioRenderClient_ReleaseBuffer(g_ws.render, avail_frames, 0);
        if (heap) free(heap);
    }
    if (SUCCEEDED(hr_ci)) CoUninitialize();
    return 0;
}

static void wasapi_sink_close_internal(void) {
    InterlockedExchange(&g_ws.running, 0);
    if (g_ws.event) SetEvent(g_ws.event);
    if (g_ws.worker) {
        WaitForSingleObject(g_ws.worker, 2000);
        CloseHandle(g_ws.worker);
        g_ws.worker = NULL;
    }
    if (g_ws.client)    { IAudioClient_Stop(g_ws.client); }
    if (g_ws.render)    { IUnknown_Release((IUnknown *)g_ws.render);     g_ws.render = NULL; }
    if (g_ws.client)    { IUnknown_Release((IUnknown *)g_ws.client);     g_ws.client = NULL; }
    if (g_ws.device)    { IUnknown_Release((IUnknown *)g_ws.device);     g_ws.device = NULL; }
    if (g_ws.enumerator){ IUnknown_Release((IUnknown *)g_ws.enumerator); g_ws.enumerator = NULL; }
    if (g_ws.event)     { CloseHandle(g_ws.event); g_ws.event = NULL; }
    if (g_ws.ring)      { free(g_ws.ring); g_ws.ring = NULL; }
    g_ws.ring_cap = 0;
    g_ws.ring_w = 0;
    g_ws.ring_r = 0;
    g_ws.buffer_frames = 0;
    g_ws.device_name[0] = '\0';
    if (InterlockedExchange(&g_ws_com_inited, 0) == 1) {
        CoUninitialize();
    }
}

static jboolean wasapi_sink_open(const wchar_t *device_hint, int sample_rate, int channels) {
    wasapi_sink_close_internal();

    HRESULT hr = CoInitializeEx(NULL, COINIT_MULTITHREADED);
    if (FAILED(hr) && hr != RPC_E_CHANGED_MODE) {
        set_error("CoInitializeEx failed: 0x%08lX", hr);
        return JNI_FALSE;
    }
    if (hr == S_OK || hr == S_FALSE) InterlockedExchange(&g_ws_com_inited, 1);

    InitializeSRWLock(&g_ws.ring_lock);

    hr = CoCreateInstance(&CLSID_MMDeviceEnumerator_local, NULL, CLSCTX_ALL,
                          &IID_IMMDeviceEnumerator_local, (void **)&g_ws.enumerator);
    if (FAILED(hr) || !g_ws.enumerator) {
        set_error("CoCreateInstance(MMDeviceEnumerator) failed: 0x%08lX", hr);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    g_ws.device = wasapi_sink_find_device(g_ws.enumerator, device_hint);
    if (!g_ws.device) {
        set_error("No compatible render device found (look for 'CABLE Input' or similar).");
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    {
        IPropertyStore *props = NULL;
        PROPVARIANT pv; PropVariantInit(&pv);
        if (SUCCEEDED(IMMDevice_OpenPropertyStore(g_ws.device, STGM_READ, &props)) && props) {
            if (SUCCEEDED(IPropertyStore_GetValue(props, &PKEY_Device_FriendlyName_local, &pv)) && pv.vt == VT_LPWSTR) {
                WideCharToMultiByte(CP_UTF8, 0, pv.pwszVal, -1, g_ws.device_name, sizeof(g_ws.device_name), NULL, NULL);
            }
            PropVariantClear(&pv);
            IUnknown_Release((IUnknown *)props);
        }
    }

    hr = IMMDevice_Activate(g_ws.device, &IID_IAudioClient_local, CLSCTX_ALL, NULL, (void **)&g_ws.client);
    if (FAILED(hr) || !g_ws.client) {
        set_error("IMMDevice_Activate(IAudioClient) failed: 0x%08lX", hr);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    WAVEFORMATEX wfx;
    memset(&wfx, 0, sizeof(wfx));
    wfx.wFormatTag      = WAVE_FORMAT_PCM;
    wfx.nChannels       = (WORD)channels;
    wfx.nSamplesPerSec  = (DWORD)sample_rate;
    wfx.wBitsPerSample  = 16;
    wfx.nBlockAlign     = (WORD)(wfx.nChannels * wfx.wBitsPerSample / 8);
    wfx.nAvgBytesPerSec = wfx.nSamplesPerSec * wfx.nBlockAlign;
    wfx.cbSize          = 0;

    DWORD flags = AUDCLNT_STREAMFLAGS_EVENTCALLBACK
                | AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM
                | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;
    REFERENCE_TIME hns_buffer = 200000;

    hr = IAudioClient_Initialize(g_ws.client, AUDCLNT_SHAREMODE_SHARED, flags,
                                  hns_buffer, 0, &wfx, NULL);
    if (FAILED(hr)) {
        set_error("IAudioClient_Initialize failed: 0x%08lX", hr);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    g_ws.event = CreateEventW(NULL, FALSE, FALSE, NULL);
    if (!g_ws.event) {
        set_error("CreateEvent failed");
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    hr = IAudioClient_SetEventHandle(g_ws.client, g_ws.event);
    if (FAILED(hr)) {
        set_error("IAudioClient_SetEventHandle failed: 0x%08lX", hr);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    hr = IAudioClient_GetBufferSize(g_ws.client, &g_ws.buffer_frames);
    if (FAILED(hr)) {
        set_error("IAudioClient_GetBufferSize failed: 0x%08lX", hr);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    hr = IAudioClient_GetService(g_ws.client, &IID_IAudioRenderClient_local, (void **)&g_ws.render);
    if (FAILED(hr) || !g_ws.render) {
        set_error("IAudioClient_GetService(IAudioRenderClient) failed: 0x%08lX", hr);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    g_ws.sample_rate = sample_rate;
    g_ws.channels    = channels;
    g_ws.ring_cap    = WS_RING_CAP;
    g_ws.ring        = (int16_t *)calloc((size_t)g_ws.ring_cap, sizeof(int16_t));
    if (!g_ws.ring) {
        set_error("malloc ring failed");
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }
    g_ws.ring_w = 0;
    g_ws.ring_r = 0;

    {
        BYTE *data = NULL;
        if (SUCCEEDED(IAudioRenderClient_GetBuffer(g_ws.render, g_ws.buffer_frames, &data)) && data) {
            memset(data, 0, (size_t)g_ws.buffer_frames * wfx.nBlockAlign);
            IAudioRenderClient_ReleaseBuffer(g_ws.render, g_ws.buffer_frames, 0);
        }
    }

    hr = IAudioClient_Start(g_ws.client);
    if (FAILED(hr)) {
        set_error("IAudioClient_Start failed: 0x%08lX", hr);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    InterlockedExchange(&g_ws.running, 1);
    g_ws.worker = CreateThread(NULL, 0, wasapi_sink_worker, NULL, 0, NULL);
    if (!g_ws.worker) {
        set_error("CreateThread worker failed");
        InterlockedExchange(&g_ws.running, 0);
        wasapi_sink_close_internal();
        return JNI_FALSE;
    }

    AE_LOG("[AudioEngine] WASAPI sink aperto su '%s' (%dHz/%dch, bufferFrames=%u)\n",
            g_ws.device_name, sample_rate, channels, g_ws.buffer_frames);

    return JNI_TRUE;
}

/* ═══════════════════════════════════════════════════════════════════════════
 *  LINUX — PulseAudio / PipeWire via dlopen (zero link-time deps).
 *
 *  Loads libpulse-simple.so.0 at runtime so the .so works on any distro,
 *  including those without PulseAudio headers or the lib installed.
 *  Falls back to a descriptive error if the lib is not present.
 *
 *  Speaker mute: mutes the default PulseAudio/PipeWire sink on nativeStart()
 *  and restores it on nativeStop(), with an atexit() safety net.
 * ═══════════════════════════════════════════════════════════════════════════*/
#elif defined(__linux__)

#include <dlfcn.h>
#include <fcntl.h>
#include <spawn.h>
#include <stdarg.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

/* ── Inline PulseAudio types — no <pulse/*.h> needed ─────────────────────── */
#define PA_SAMPLE_S16LE   3
#define PA_STREAM_PLAYBACK 1
#define PA_STREAM_RECORD   2

typedef struct { int format; uint32_t rate; uint8_t channels; } pa_sample_spec_t;
typedef struct {
    uint32_t maxlength, tlength, prebuf, minreq, fragsize;
} pa_buffer_attr_t;

/* ── Function pointers loaded via dlopen ─────────────────────────────────── */
static void *g_libpulse = NULL;

static void* (*fn_pa_simple_new)(
    const char*, const char*, int, const char*, const char*,
    const pa_sample_spec_t*, const void*, const pa_buffer_attr_t*, int*) = NULL;
static int   (*fn_pa_simple_read)  (void*, void*, size_t, int*) = NULL;
static int   (*fn_pa_simple_write) (void*, const void*, size_t, int*) = NULL;
static void  (*fn_pa_simple_free)  (void*)                      = NULL;
static const char* (*fn_pa_strerror)(int)                       = NULL;
/* Opzionale: se manca (libpulse molto vecchia) il motore ricade sul percorso
 * bloccante storico invece di fallire. */
static uint64_t (*fn_pa_simple_get_latency)(void*, int*)        = NULL;

static int load_libpulse(void) {
    if (g_libpulse) return 1;
    const char *libs[] = {
        "libpulse-simple.so.0", "libpulse-simple.so", NULL
    };
    for (int i = 0; libs[i]; i++) {
        g_libpulse = dlopen(libs[i], RTLD_LAZY | RTLD_LOCAL);
        if (g_libpulse) break;
    }
    if (!g_libpulse) {
        set_error("libpulse-simple not found. "
                  "Install pulseaudio or pipewire-pulse:\n"
                  "  Debian/RPi OS : sudo apt install pulseaudio-utils\n"
                  "  Fedora        : sudo dnf install pipewire-pulseaudio\n"
                  "  Arch          : sudo pacman -S pipewire-pulse");
        return 0;
    }
    fn_pa_simple_new   = dlsym(g_libpulse, "pa_simple_new");
    fn_pa_simple_read  = dlsym(g_libpulse, "pa_simple_read");
    fn_pa_simple_write = dlsym(g_libpulse, "pa_simple_write");
    fn_pa_simple_free  = dlsym(g_libpulse, "pa_simple_free");
    fn_pa_strerror     = dlsym(g_libpulse, "pa_strerror");
    fn_pa_simple_get_latency = dlsym(g_libpulse, "pa_simple_get_latency");
    if (!fn_pa_simple_new || !fn_pa_simple_read || !fn_pa_simple_write || !fn_pa_simple_free) {
        set_error("Failed to resolve symbols from libpulse-simple");
        dlclose(g_libpulse);
        g_libpulse = NULL;
        return 0;
    }
    return 1;
}

/* -- Capture stream that cannot be moved -------------------------------------
 * pa_simple lets the sound server move the stream when its source goes away.
 * Unplugging the captured output then went on with another source: another
 * output, or (PulseAudio) the default source, a microphone, sent to every
 * listener. PA_STREAM_DONT_MOVE ends the stream instead, and only the full
 * API can ask for it. These functions take the place of pa_simple_* for the
 * capture, with the same behaviour otherwise (flags and semantics). */
#define PA_CONTEXT_READY_       4
#define PA_CONTEXT_FAILED_      5
#define PA_CONTEXT_TERMINATED_  6
#define PA_STREAM_READY_        2
#define PA_STREAM_FAILED_       3
#define PA_STREAM_TERMINATED_   4
#define PA_ERR_NODATA_          21  /* pa_stream_get_latency: not known yet   */
#define PA_CAPTURE_FLAGS        (0x0002 | 0x0008 | 0x0200 | 0x2000)
        /* INTERPOLATE_TIMING | AUTO_TIMING_UPDATE | DONT_MOVE | ADJUST_LATENCY */

#define PA_SUBSCRIBE_SERVER     0x0080  /* the default output is part of it    */

/* pa_server_info, as in pulse/introspect.h: its layout has never changed. */
typedef struct {
    const char *user_name, *host_name, *server_version, *server_name;
    pa_sample_spec_t sample_spec;
    const char *default_sink_name, *default_source_name;
} pa_server_info_t;

typedef void (*pa_notify_t)(void *, void *);
typedef void (*pa_event_t)(void *, int, uint32_t, void *);
typedef void (*pa_server_info_cb_t)(void *, const pa_server_info_t *, void *);
typedef void (*pa_request_t)(void *, size_t, void *);

static struct {
    void *(*ml_new)(void);            int (*ml_start)(void *);
    void (*ml_stop)(void *);          void (*ml_free)(void *);
    void (*ml_lock)(void *);          void (*ml_unlock)(void *);
    void (*ml_wait)(void *);          void (*ml_signal)(void *, int);
    void *(*ml_api)(void *);
    void *(*ctx_new)(void *, const char *);
    int (*ctx_connect)(void *, const char *, int, const void *);
    void (*ctx_disconnect)(void *);   void (*ctx_unref)(void *);
    int (*ctx_state)(void *);         int (*ctx_errno)(void *);
    void (*ctx_state_cb)(void *, pa_notify_t, void *);
    void (*ctx_event_cb)(void *, pa_event_t, void *);
    void *(*ctx_subscribe)(void *, int, void *, void *);
    void *(*ctx_server_info)(void *, pa_server_info_cb_t, void *);
    void (*op_unref)(void *);
    void *(*st_new)(void *, const char *, const pa_sample_spec_t *, const void *);
    int (*st_record)(void *, const char *, const pa_buffer_attr_t *, int);
    int (*st_disconnect)(void *);     void (*st_unref)(void *);
    int (*st_state)(void *);
    void (*st_state_cb)(void *, pa_notify_t, void *);
    void (*st_read_cb)(void *, pa_request_t, void *);
    void (*st_latency_cb)(void *, pa_notify_t, void *);
    int (*st_peek)(void *, const void **, size_t *);
    int (*st_drop)(void *);
    int (*st_latency)(void *, uint64_t *, int *);
    const char *(*st_device)(void *);
} pa;

static int load_capture_api(void) {
    static int ready = 0;
    if (ready) return 1;
    const struct { void *slot; const char *name; } syms[] = {
        { &pa.ml_new,         "pa_threaded_mainloop_new" },
        { &pa.ml_start,       "pa_threaded_mainloop_start" },
        { &pa.ml_stop,        "pa_threaded_mainloop_stop" },
        { &pa.ml_free,        "pa_threaded_mainloop_free" },
        { &pa.ml_lock,        "pa_threaded_mainloop_lock" },
        { &pa.ml_unlock,      "pa_threaded_mainloop_unlock" },
        { &pa.ml_wait,        "pa_threaded_mainloop_wait" },
        { &pa.ml_signal,      "pa_threaded_mainloop_signal" },
        { &pa.ml_api,         "pa_threaded_mainloop_get_api" },
        { &pa.ctx_new,        "pa_context_new" },
        { &pa.ctx_connect,    "pa_context_connect" },
        { &pa.ctx_disconnect, "pa_context_disconnect" },
        { &pa.ctx_unref,      "pa_context_unref" },
        { &pa.ctx_state,      "pa_context_get_state" },
        { &pa.ctx_errno,      "pa_context_errno" },
        { &pa.ctx_state_cb,   "pa_context_set_state_callback" },
        { &pa.ctx_event_cb,   "pa_context_set_subscribe_callback" },
        { &pa.ctx_subscribe,  "pa_context_subscribe" },
        { &pa.ctx_server_info, "pa_context_get_server_info" },
        { &pa.op_unref,       "pa_operation_unref" },
        { &pa.st_new,         "pa_stream_new" },
        { &pa.st_record,      "pa_stream_connect_record" },
        { &pa.st_disconnect,  "pa_stream_disconnect" },
        { &pa.st_unref,       "pa_stream_unref" },
        { &pa.st_state,       "pa_stream_get_state" },
        { &pa.st_state_cb,    "pa_stream_set_state_callback" },
        { &pa.st_read_cb,     "pa_stream_set_read_callback" },
        { &pa.st_latency_cb,  "pa_stream_set_latency_update_callback" },
        { &pa.st_peek,        "pa_stream_peek" },
        { &pa.st_drop,        "pa_stream_drop" },
        { &pa.st_latency,     "pa_stream_get_latency" },
        { &pa.st_device,      "pa_stream_get_device_name" },
    };
    for (size_t i = 0; i < sizeof(syms) / sizeof(syms[0]); i++) {
        /* libpulse is a dependency of libpulse-simple: found through it. */
        void *f = dlsym(g_libpulse, syms[i].name);
        if (!f) { set_error("libpulse has no %s", syms[i].name); return 0; }
        memcpy(syms[i].slot, &f, sizeof(f));
    }
    ready = 1;
    return 1;
}

typedef struct {
    void *ml, *ctx, *st;
    const uint8_t *data;      /* the fragment being read, NULL = none */
    size_t len, pos;
    char device[528];         /* the monitor in use, as the server names it */
    _Atomic int moved;        /* automatic: the default output is another one */
} cap_t;

static _Atomic int g_pa_stopping;    /* below, with the state of the engine */

/* The capture being opened or read, for a stop that comes from another thread:
 * it must be able to wake it, and never touch one that is being freed. */
static pthread_mutex_t g_cap_mx = PTHREAD_MUTEX_INITIALIZER;
static cap_t *g_cap_live = NULL;

static void cap_set_live(cap_t *c) {
    pthread_mutex_lock(&g_cap_mx);
    g_cap_live = c;
    pthread_mutex_unlock(&g_cap_mx);
}

static void cap_on_change(void *obj, void *user) { (void)obj; pa.ml_signal(((cap_t *)user)->ml, 0); }
static void cap_on_data(void *obj, size_t n, void *user) { (void)obj; (void)n; pa.ml_signal(((cap_t *)user)->ml, 0); }

/* The sink the app creates for the microphone of the clients. Following it
 * would send the clients their own voice. */
#define OWN_MIC_SINK "WFAS_VirtualMic"

/* Automatic choice: the capture follows the default output. When an output
 * goes away (a monitor that sleeps, a headset) the capture goes on with
 * another one, which stays valid and silent after the first comes back. The
 * server says when the default changes: nothing is polled. */
static void cap_on_server_info(void *ctx, const pa_server_info_t *info, void *user) {
    (void)ctx;
    cap_t *c = (cap_t *)user;
    const char *sink = info ? info->default_sink_name : NULL;
    /* '@': a server with no output yet gives the alias instead of a name. */
    if (!sink || !sink[0] || sink[0] == '@' || strcmp(sink, OWN_MIC_SINK) == 0) return;
    char monitor[sizeof(c->device)];
    snprintf(monitor, sizeof(monitor), "%s.monitor", sink);
    c->moved = strcmp(monitor, c->device) != 0;
    pa.ml_signal(c->ml, 0);
}

static void cap_ask_default(cap_t *c) {
    void *op = pa.ctx_server_info(c->ctx, cap_on_server_info, c);
    if (op) pa.op_unref(op);
}

static void cap_on_event(void *ctx, int type, uint32_t index, void *user) {
    (void)ctx; (void)type; (void)index;
    cap_ask_default((cap_t *)user);
}

/* With the lock held, once the stream works. The question right after the
 * subscription covers a change that came before it. */
static void cap_follow_default(cap_t *c) {
    const char *real = pa.st_device(c->st);
    if (!real) return;
    snprintf(c->device, sizeof(c->device), "%s", real);
    pa.ctx_event_cb(c->ctx, cap_on_event, c);
    void *op = pa.ctx_subscribe(c->ctx, PA_SUBSCRIBE_SERVER, NULL, NULL);
    if (op) pa.op_unref(op);
    cap_ask_default(c);
}

static int cap_moved(void *h) { return h && ((cap_t *)h)->moved; }

/* With the lock held: whether context and stream still work. */
static int cap_alive(cap_t *c) {
    int cs = pa.ctx_state(c->ctx);
    if (cs == PA_CONTEXT_FAILED_ || cs == PA_CONTEXT_TERMINATED_) return 0;
    if (!c->st) return 1;
    int ss = pa.st_state(c->st);
    return ss != PA_STREAM_FAILED_ && ss != PA_STREAM_TERMINATED_;
}

static void cap_free(void *h) {
    cap_t *c = (cap_t *)h;
    if (!c) return;
    pthread_mutex_lock(&g_cap_mx);
    if (g_cap_live == c) g_cap_live = NULL;
    pthread_mutex_unlock(&g_cap_mx);
    if (c->ml) pa.ml_stop(c->ml);
    if (c->st) { pa.st_disconnect(c->st); pa.st_unref(c->st); }
    if (c->ctx) { pa.ctx_disconnect(c->ctx); pa.ctx_unref(c->ctx); }
    if (c->ml) pa.ml_free(c->ml);
    free(c);
}

static void *cap_new(const char *device, int follow, const pa_sample_spec_t *ss,
                     const pa_buffer_attr_t *attr, int *error) {
    cap_t *c = (cap_t *)calloc(1, sizeof(cap_t));
    if (!c) return NULL;
    *error = 0;
    c->ml = pa.ml_new();
    if (c->ml) c->ctx = pa.ctx_new(pa.ml_api(c->ml), "WiFi Audio Streaming");
    if (!c->ctx) { cap_free(c); return NULL; }
    cap_set_live(c);
    pa.ctx_state_cb(c->ctx, cap_on_change, c);
    if (pa.ctx_connect(c->ctx, NULL, 0, NULL) < 0) { *error = pa.ctx_errno(c->ctx); cap_free(c); return NULL; }
    pa.ml_lock(c->ml);
    int ok = pa.ml_start(c->ml) >= 0;
    while (ok && pa.ctx_state(c->ctx) != PA_CONTEXT_READY_) {
        if (g_pa_stopping || !cap_alive(c)) ok = 0; else pa.ml_wait(c->ml);
    }
    if (ok) ok = (c->st = pa.st_new(c->ctx, "Loopback Capture", ss, NULL)) != NULL;
    if (ok) {
        pa.st_state_cb(c->st, cap_on_change, c);
        pa.st_read_cb(c->st, cap_on_data, c);
        pa.st_latency_cb(c->st, cap_on_change, c);
        ok = pa.st_record(c->st, device, attr, PA_CAPTURE_FLAGS) >= 0;
    }
    while (ok && pa.st_state(c->st) != PA_STREAM_READY_) {
        if (g_pa_stopping || !cap_alive(c)) ok = 0; else pa.ml_wait(c->ml);
    }
    /* What the server really connected: never another source than the one asked. */
    if (ok) {
        const char *real = pa.st_device(c->st);
        if (real && device[0] != '@' && strcmp(real, device) != 0) {
            AE_LOG("[AudioEngine/Linux] asked for %s, got %s: refused.\n", device, real);
            ok = 0;
        }
    }
    if (!ok) *error = pa.ctx_errno(c->ctx);
    else if (follow) cap_follow_default(c);
    pa.ml_unlock(c->ml);
    if (!ok) { cap_free(c); return NULL; }
    return c;
}

static int cap_read(void *h, void *out, size_t bytes, int *error) {
    cap_t *c = (cap_t *)h;
    uint8_t *dst = (uint8_t *)out;
    int ok = 1;
    pa.ml_lock(c->ml);
    while (bytes > 0) {
        if (!cap_alive(c)) { ok = 0; break; }
        if (!c->data) {
            const void *d = NULL;
            size_t n = 0;
            if (pa.st_peek(c->st, &d, &n) < 0) { ok = 0; break; }
            if (n == 0) {
                /* An output that plays nothing may give nothing at all: a
                 * change of the default one must not wait for it. */
                if (g_pa_stopping || c->moved) { ok = 0; break; }
                pa.ml_wait(c->ml);
                continue;
            }
            if (!d) {                       /* a hole: nothing was recorded there */
                if (pa.st_drop(c->st) < 0) { ok = 0; break; }
                continue;
            }
            c->data = (const uint8_t *)d; c->len = n; c->pos = 0;
        }
        size_t take = c->len - c->pos;
        if (take > bytes) take = bytes;
        memcpy(dst, c->data + c->pos, take);
        dst += take; bytes -= take; c->pos += take;
        if (c->pos == c->len) {
            c->data = NULL;
            if (pa.st_drop(c->st) < 0) { ok = 0; break; }
        }
    }
    if (!ok) *error = pa.ctx_errno(c->ctx);
    pa.ml_unlock(c->ml);
    return ok ? 0 : -1;
}

static uint64_t cap_get_latency(void *h, int *error) {
    cap_t *c = (cap_t *)h;
    uint64_t t = (uint64_t)-1;
    int negative = 0;
    pa.ml_lock(c->ml);
    for (;;) {
        if (!cap_alive(c)) { *error = pa.ctx_errno(c->ctx); t = (uint64_t)-1; break; }
        if (pa.st_latency(c->st, &t, &negative) >= 0) { if (negative) t = 0; break; }
        *error = pa.ctx_errno(c->ctx);
        if (*error != PA_ERR_NODATA_ || g_pa_stopping) { t = (uint64_t)-1; break; }
        pa.ml_wait(c->ml);
    }
    pa.ml_unlock(c->ml);
    return t;
}

/* Wakes an opening or a read that waits, for the stop. */
static void cap_wake(void) {
    pthread_mutex_lock(&g_cap_mx);
    cap_t *c = g_cap_live;
    if (c) {
        pa.ml_lock(c->ml);
        pa.ml_signal(c->ml, 0);
        pa.ml_unlock(c->ml);
    }
    pthread_mutex_unlock(&g_cap_mx);
}

/* ── Stop-flag for safe shutdown ──────────────────────────────────────────── */
static void              *g_pa_stream      = NULL;
static _Atomic int        g_pa_initialized = 0;
static _Atomic int        g_pa_stopping    = 0;
static _Atomic int        g_pa_reading     = 0;

/* ── Saved config (for stream recreation on error) ────────────────────────── */
static int     g_pa_rate       = 48000;
static int     g_pa_channels   = 2;
static int     g_pa_frame_bytes = 4;      /* channels * sizeof(int16_t) */
static int     g_pa_frag_frames = 240;    /* PA_FRAG_MS a g_pa_rate            */
static int16_t *g_pa_scratch    = NULL;   /* buffer per lo scarto del backlog  */
static size_t   g_pa_scratch_sz = 0;
static int     g_pa_err_streak  = 0;      /* errori consecutivi di read        */
static int     g_pa_read_n      = 0;      /* contatore per il campionamento    */
static int     g_pa_lat_min     = INT32_MAX;  /* minimo di arretrato nella finestra */
static int     g_pa_lat_n       = 0;      /* campioni raccolti nella finestra  */
/* Frames of the reported latency that reading cannot remove: the latency of
 * the source itself. pa_simple_get_latency on a record stream is the source
 * latency plus the audio waiting for us, and the first part grows with the
 * PipeWire quantum: a game (Wine/Proton) that asks for a large one makes it
 * 40-100 ms by itself. Treating it as backlog cut real audio at the end of
 * every window, an audible glitch every 2 s. It is learned when a trim turns
 * out to remove nothing, and follows a source that gets faster at once. */
static int     g_pa_floor       = 0;
static int     g_pa_prev_min    = -1;     /* window minimum before the last one */
/* Backlog is recovered gradually, not cut: cutting it threw real audio away,
 * one gap per window, which is the "glitch every 2 s" heard under a heavy game
 * (RDR2 through Proton), where the capture thread falls behind now and then
 * and the backlog is real. While g_pa_drain > 0 each read takes PA_DRAIN_PERMILLE
 * more input frames than it returns and resamples them (linear): about 1%
 * faster, 17 cents of pitch for a few seconds, and no gap. */
static int     g_pa_drain       = 0;      /* frames still to recover           */
static int     g_pa_drained     = 0;      /* frames recovered in this window   */

/* ── Politica di latenza ───────────────────────────────────────────────────────
 * WASAPI in loopback tiene un ring da 200 ms e RISCRIVE i campioni piu' vecchi
 * quando il consumatore resta indietro: su Windows l'arretrato si scarta da
 * solo. pa_simple non lo fa — quello che non leggi resta in coda per sempre e
 * diventa latenza permanente. Qui replichiamo quel comportamento a mano.
 *
 * DUE REGOLE, e la seconda e' quella che conta:
 *
 *  1. Tetto duro a HARD_MS: e' l'equivalente esatto del ring WASAPI che
 *     sovrascrive. Scatta solo in emergenza.
 *
 *  2. Sfoltimento sul MINIMO di una finestra lunga. L'arretrato istantaneo
 *     oscilla di continuo: reagire a ogni picco significa buttare audio buono
 *     in continuazione — audio glitchato e CPU sprecata. Il *minimo* su ~2 s
 *     invece e' l'arretrato che non se ne va da solo, cioe' latenza vera. Solo
 *     quello viene scartato, al massimo una volta ogni finestra.
 *
 * La latenza si campiona una volta ogni PA_LAT_SAMPLE_EVERY read: ogni
 * chiamata a pa_simple_* prende il lock del mainloop di PulseAudio, cioe' un
 * handshake col thread del server. Sono la voce di costo dominante di questo
 * percorso e vanno tenute al minimo indispensabile.
 * ───────────────────────────────────────────────────────────────────────────*/
#define PA_FRAG_MS              5
#define PA_LAT_SAMPLE_EVERY     4   /* campiona la latenza ogni 4 read (~40 ms) */
#define PA_TRIM_WINDOW         50   /* 50 campioni * 40 ms ≈ 2 s               */
#define PA_BACKLOG_TARGET_MS   25   /* arretrato a cui si punta                */
#define PA_BACKLOG_MARGIN_MS   15   /* isteresi: sotto target+margine non si tocca */
#define PA_BACKLOG_HARD_MS    200   /* tetto duro, come il ring WASAPI         */
#define PA_MAXLENGTH_MS       500   /* server-side room before it drops audio  */
#define PA_DRAIN_PERMILLE      10   /* gradual recovery: 1% more input per read */

/* ── Speaker mute / restore ───────────────────────────────────────────────── */
static int  g_did_mute_sink      = 0;
static int  g_linux_atexit_reg   = 0;

static void linux_restore_sink_mute(void);  /* forward */

static void linux_unmute_left(void);        /* forward */
static void linux_probe_reset(void);
static double pa_ms_since(const struct timespec *t0);

static void linux_atexit_handler(void) { linux_restore_sink_mute(); linux_unmute_left(); }

/* Runs pactl without a shell: the name of an output comes from outside (the
 * sound server, the settings) and must never be read as a command. LC_ALL=C
 * keeps "yes"/"no" untranslated. The first line of the output goes to [out]. */
static int run_pactl(char *const argv[], char *out, size_t out_size) {
    extern char **environ;
    int fd[2];
    if (out && out_size) out[0] = '\0';
    if (pipe2(fd, O_CLOEXEC) != 0) return 0;

    size_t n = 0;
    while (environ[n]) n++;
    char **env = (char **)calloc(n + 2, sizeof(char *));
    if (!env) { close(fd[0]); close(fd[1]); return 0; }
    size_t k = 0;
    for (size_t e = 0; e < n; e++)
        if (strncmp(environ[e], "LC_ALL=", 7) != 0) env[k++] = environ[e];
    env[k] = (char *)"LC_ALL=C";

    posix_spawn_file_actions_t fa;
    posix_spawn_file_actions_init(&fa);
    posix_spawn_file_actions_addopen(&fa, 0, "/dev/null", O_RDONLY, 0);
    posix_spawn_file_actions_adddup2(&fa, fd[1], 1);
    posix_spawn_file_actions_addopen(&fa, 2, "/dev/null", O_WRONLY, 0);
    pid_t pid = -1;
    int rc = posix_spawnp(&pid, "pactl", &fa, NULL, argv, env);
    posix_spawn_file_actions_destroy(&fa);
    free(env);
    close(fd[1]);

    if (rc == 0) {
        FILE *fp = fdopen(fd[0], "r");
        if (fp) {
            char rest[256];
            if (out && out_size && fgets(out, (int)out_size, fp)) out[strcspn(out, "\r\n")] = '\0';
            while (fgets(rest, sizeof(rest), fp)) { }
            fclose(fp);
        } else close(fd[0]);
        int status = 0;
        /* The JVM may reap the child first: what counts is the output. */
        if (waitpid(pid, &status, 0) < 0) return 1;
        return WIFEXITED(status) && WEXITSTATUS(status) == 0;
    }
    close(fd[0]);
    return 0;
}

/* The output that was muted, by name: the default one can change meanwhile, and
 * giving the sound back to the new default left the old one muted. */
static char g_muted_sink[512];
/* One that was unplugged before the sound could be given back: the server
 * remembers it muted, so it is tried again at the next start and at the exit. */
static char g_left_muted[512];
static char g_no_mute_sink[512];           /* see the mute probe */

static int linux_unmute(const char *sink) {
    char *set[] = { "pactl", "--", "set-sink-mute", (char *)sink, "0", NULL };
    return run_pactl(set, NULL, 0);
}

static void linux_mute_sink(const char *sink) {
    if (g_left_muted[0] && linux_unmute(g_left_muted)) g_left_muted[0] = '\0';
    char *get[] = { "pactl", "--", "get-sink-mute", (char *)sink, NULL };
    char *set[] = { "pactl", "--", "set-sink-mute", (char *)sink, "1", NULL };
    char buf[64];
    g_did_mute_sink = 0;
    if (strcmp(sink, g_no_mute_sink) == 0) return;
    if (!run_pactl(get, buf, sizeof(buf)) || strstr(buf, "yes")) return;   /* already muted: leave it alone */
    if (!run_pactl(set, NULL, 0)) return;
    snprintf(g_muted_sink, sizeof(g_muted_sink), "%s", sink);
    g_did_mute_sink = 1;
    linux_probe_reset();
    AE_LOG("[AudioEngine/Linux] Output muted: %s\n", sink);

    if (!g_linux_atexit_reg) {
        g_linux_atexit_reg = 1;
        atexit(linux_atexit_handler);
    }
}

static void linux_restore_sink_mute(void) {
    if (!g_did_mute_sink) return;
    g_did_mute_sink = 0;
    if (!linux_unmute(g_muted_sink)) memcpy(g_left_muted, g_muted_sink, sizeof(g_left_muted));
    AE_LOG("[AudioEngine/Linux] Output unmuted: %s\n", g_muted_sink);
}

static void linux_unmute_left(void) {
    if (g_left_muted[0] && linux_unmute(g_left_muted)) g_left_muted[0] = '\0';
}

/* -- Mute probe --------------------------------------------------------------
 * On some outputs (virtual ones, above all) the mute silences the monitor too,
 * and the stream would carry silence. Same check as on Windows (issue #35):
 * after a silence with the output muted, unmute it for a moment. Sound that is
 * there only while unmuted, and stops once muted again, means that this output
 * cannot be muted: it stays unmuted, and is not muted again in this run. */
enum { LP_IDLE = 0, LP_UNMUTED = 1, LP_REMUTED = 2 };
#define LP_FIRST_WAIT_MS 3000.0
#define LP_MAX_WAIT_MS   30000.0
#define LP_WINDOW_MS     600.0
/* Audio captured before a mute change can still be queued: ignore it. */
#define LP_GRACE_MS      200.0

static int             g_lp_state   = LP_IDLE;
static double          g_lp_wait_ms = LP_FIRST_WAIT_MS;
static struct timespec g_lp_t0;            /* last sound, or start of the phase */
static void linux_probe_reset(void) {
    g_lp_state   = LP_IDLE;
    g_lp_wait_ms = LP_FIRST_WAIT_MS;
    clock_gettime(CLOCK_MONOTONIC, &g_lp_t0);
}

static int linux_probe_mute(int muted) {
    char *set[] = { "pactl", "--", "set-sink-mute", g_muted_sink, muted ? "1" : "0", NULL };
    int ok = run_pactl(set, NULL, 0);
    clock_gettime(CLOCK_MONOTONIC, &g_lp_t0);
    return ok;
}

/* After every read, with the audio it gave. */
static void linux_probe_step(const int16_t *pcm, int samples) {
    if (!g_did_mute_sink) return;
    int heard = 0;
    for (int i = 0; i < samples && !heard; i++) heard = pcm[i] != 0;
    double ms = pa_ms_since(&g_lp_t0);

    switch (g_lp_state) {
    case LP_IDLE:
        if (heard) { linux_probe_reset(); return; }
        if (ms >= g_lp_wait_ms && linux_probe_mute(0)) g_lp_state = LP_UNMUTED;
        return;
    case LP_UNMUTED:
        if (heard && ms >= LP_GRACE_MS) {
            linux_probe_mute(1);
            g_lp_state = LP_REMUTED;
        } else if (ms >= LP_WINDOW_MS) {
            /* Silent even so: nothing is playing. Look again later. */
            linux_probe_mute(1);
            g_lp_state = LP_IDLE;
            g_lp_wait_ms = (g_lp_wait_ms * 2 > LP_MAX_WAIT_MS) ? LP_MAX_WAIT_MS : g_lp_wait_ms * 2;
        }
        return;
    case LP_REMUTED:
        if (heard && ms >= LP_GRACE_MS) { linux_probe_reset(); return; }   /* it works muted */
        if (ms >= LP_WINDOW_MS) {
            memcpy(g_no_mute_sink, g_muted_sink, sizeof(g_no_mute_sink));
            linux_restore_sink_mute();
            g_lp_state = LP_IDLE;
            AE_LOG("[AudioEngine/Linux] Mute silences the capture of this output: left unmuted.\n");
        }
        return;
    }
}

/* -- What is captured --------------------------------------------------------
 * The monitor of an output, always: never a source name on its own, which
 * could be a microphone. */
static char g_capture_id[512];     /* chosen by the user, empty = automatic    */
static char g_sink_name[512];      /* the output in use                        */
static char g_monitor_name[528];

static void choose_monitor(void) {
    g_sink_name[0] = '\0';
    if (g_capture_id[0]) {
        snprintf(g_sink_name, sizeof(g_sink_name), "%s", g_capture_id);
    } else {
        char *argv[] = { "pactl", "get-default-sink", NULL };
        run_pactl(argv, g_sink_name, sizeof(g_sink_name));
    }
    if (g_sink_name[0]) snprintf(g_monitor_name, sizeof(g_monitor_name), "%s.monitor", g_sink_name);
    /* No pactl: the server knows the monitor of its default output by this
     * name. No name at all would be the default source, a microphone. */
    else snprintf(g_monitor_name, sizeof(g_monitor_name), "@DEFAULT_MONITOR@");
}

/* ── Helper temporali ─────────────────────────────────────────────────────── */
static double pa_ms_since(const struct timespec *t0) {
    struct timespec t1;
    clock_gettime(CLOCK_MONOTONIC, &t1);
    return (double)(t1.tv_sec - t0->tv_sec) * 1000.0
         + (double)(t1.tv_nsec - t0->tv_nsec) / 1e6;
}

/* ── pa_avail_frames — quanti frame sono gia' pronti da leggere ───────────────
 * L'equivalente di IAudioCaptureClient_GetNextPacketSize su WASAPI.
 * pa_simple imposta PA_STREAM_INTERPOLATE_TIMING, quindi la latenza viene
 * interpolata in locale: la chiamata e' economica, niente round-trip.
 * Restituisce -1 se libpulse e' troppo vecchia per esporre la funzione; i
 * chiamanti in quel caso ricadono sul comportamento bloccante storico.
 * ───────────────────────────────────────────────────────────────────────────*/
static int pa_avail_frames(void) {
    if (!fn_pa_simple_get_latency || !g_pa_stream || g_pa_rate <= 0) return -1;
    int err = 0;
    uint64_t usec = cap_get_latency(g_pa_stream, &err);
    if (usec == (uint64_t)-1) return -1;
    uint64_t frames = (usec * (uint64_t)g_pa_rate) / 1000000ULL;
    if (frames > (uint64_t)INT32_MAX) return INT32_MAX;
    return (int)frames;
}

/* ── pulse_discard_frames — butta via N frame di audio vecchio ────────────────
 * Una sola pa_simple_read verso lo scratch: i dati ci sono gia' (li abbiamo
 * appena misurati), quindi non blocca. Se l'arretrato eccede lo scratch
 * significa che qualcosa e' andato molto storto: flush secco.
 * ───────────────────────────────────────────────────────────────────────────*/
static double pulse_discard_frames(int frames) {
    if (frames <= 0 || !g_pa_stream || !g_pa_scratch) return 0.0;
    struct timespec t0;
    clock_gettime(CLOCK_MONOTONIC, &t0);

    /* Si scarta SEMPRE leggendo. pa_simple_flush non e' un'alternativa: su uno
     * stream di record libpulse la rifiuta, e un ramo che "scarta" senza
     * scartare niente lascia l'arretrato dov'e' — in silenzio. Leggere e
     * buttare e' una memcpy: costa nulla e funziona sempre.
     * Il ciclo e' limitato perche' lo scratch copre il tetto duro (200 ms):
     * per un arretrato di qualche secondo bastano pochi giri. */
    const int max_per_read = (int)(g_pa_scratch_sz / (size_t)g_pa_frame_bytes);
    if (max_per_read <= 0) return 0.0;

    int dropped = 0;
    for (int i = 0; i < 64 && dropped < frames && !g_pa_stopping; i++) {
        int n = frames - dropped;
        if (n > max_per_read) n = max_per_read;
        int err = 0;
        if (cap_read(g_pa_stream, g_pa_scratch,
                              (size_t)n * (size_t)g_pa_frame_bytes, &err) < 0) {
            AE_LOG("[AudioEngine/Linux] Scarto interrotto: %s\n",
                   fn_pa_strerror ? fn_pa_strerror(err) : "?");
            break;
        }
        dropped += n;
    }

    if (dropped > 0)
        AE_LOG("[AudioEngine/Linux] Scartati %d ms di arretrato.\n",
               dropped * 1000 / g_pa_rate);
    /* The time the reads waited: audio that was really queued is read at
     * once, audio that was not yet there makes them block. */
    return pa_ms_since(&t0);
}

/* Whether a discard of [frames] that took [waited_ms] had to wait for the
 * audio it threw away: then it was not backlog but latency of the source. */
static int pulse_discard_waited(int frames, double waited_ms) {
    if (frames <= 0 || g_pa_rate <= 0) return 0;
    double ms = (double)frames * 1000.0 / (double)g_pa_rate;
    return (waited_ms >= ms * 0.5) ? 1 : 0;
}

/* ── pulse_open_stream — crea lo stream di cattura ───────────────────────────*/
static int pulse_open_stream(void) {
    pa_sample_spec_t ss;
    ss.format   = PA_SAMPLE_S16LE;
    ss.rate     = (uint32_t)g_pa_rate;
    ss.channels = (uint8_t)g_pa_channels;

    uint32_t frag = (uint32_t)((uint64_t)g_pa_rate * g_pa_channels * 2
                             * PA_FRAG_MS / 1000);
    if (frag < 256) frag = 256;

    /* The most the server keeps for us before it drops audio. frag * 8 was
     * 40 ms: less than one PipeWire quantum of a game (1024-2048 frames,
     * 21-43 ms), so a capture thread a little late on a loaded machine made
     * the server overrun and throw audio away, a click with nothing to
     * mend it downstream. 500 ms is room for any stall; latency stays
     * where the backlog policy below keeps it (fragsize and the trims). */
    uint32_t room = (uint32_t)((uint64_t)g_pa_rate * g_pa_channels * 2
                             * PA_MAXLENGTH_MS / 1000);
    pa_buffer_attr_t attr;
    attr.maxlength = (room > frag * 8) ? room : frag * 8;
    attr.tlength   = (uint32_t)-1;
    attr.prebuf    = (uint32_t)-1;
    attr.minreq    = (uint32_t)-1;
    attr.fragsize  = frag;

    int error = 0;
    void *s = cap_new(g_monitor_name, !g_capture_id[0], &ss, &attr, &error);

    if (!s) {
        if (g_pa_stopping) return 0;    /* given up because of the stop */
        const char *msg = !error ? "not available" : fn_pa_strerror ? fn_pa_strerror(error) : "unknown";
        set_error("Capture not opened: %s (device: %s)", msg, g_monitor_name);
        return 0;
    }

    g_pa_stream      = s;
    g_pa_frame_bytes = g_pa_channels * (int)sizeof(int16_t);
    g_pa_frag_frames = (int)(frag / (uint32_t)g_pa_frame_bytes);
    if (g_pa_frag_frames < 1) g_pa_frag_frames = 1;

    /* Lo scratch deve reggere lo scarto piu' grande previsto, cioe' il tetto
     * duro: ~38 KB a 48 kHz stereo. Cosi' un solo pa_simple_read basta sempre. */
    size_t need = (size_t)(g_pa_rate * PA_BACKLOG_HARD_MS / 1000)
                * (size_t)g_pa_frame_bytes;
    if (g_pa_scratch_sz < need) {
        int16_t *p = (int16_t *)realloc(g_pa_scratch, need);
        if (p) { g_pa_scratch = p; g_pa_scratch_sz = need; }
    }
    return 1;
}

/* ── pulse_prime_stream — parti allineato al "live" ──────────────────────────*/
static void pulse_prime_stream(void) {
    if (!g_pa_stream) return;

    g_pa_read_n  = 0;
    g_pa_lat_min = INT32_MAX;
    g_pa_lat_n   = 0;
    g_pa_floor     = 0;
    g_pa_prev_min  = -1;
    g_pa_drain     = 0;
    g_pa_drained   = 0;

    if (fn_pa_simple_get_latency) {
        /* Allineati al "live". Serve un ciclo, non un colpo solo: mentre
         * scartiamo arriva altro audio, e all'avvio l'arretrato puo' essere
         * grosso (pa_simple_new + il popen di pactl per il mute ci mettono il
         * loro tempo, e intanto il server accoda). */
        const int target = g_pa_rate * PA_BACKLOG_TARGET_MS / 1000;
        for (int i = 0; i < 16 && !g_pa_stopping; i++) {
            int avail = pa_avail_frames();
            if (avail < 0 || avail <= g_pa_floor + target) break;
            int cut = avail - g_pa_floor - target;
            if (pulse_discard_waited(cut, pulse_discard_frames(cut))) {
                /* Nothing was queued: the source itself is that slow. */
                g_pa_floor = (avail - target > 0) ? avail - target : 0;
                break;
            }
        }
        return;
    }

    /* libpulse senza introspezione: ricadiamo sul drain a tempo storico. */
    uint32_t drain_bytes = (uint32_t)((uint64_t)g_pa_rate * g_pa_frame_bytes * 10 / 1000);
    if (drain_bytes < 256) drain_bytes = 256;
    double expected_ms = (double)drain_bytes
                       / ((double)g_pa_rate * (double)g_pa_frame_bytes) * 1000.0;

    int16_t *tmp = (int16_t *)malloc(drain_bytes);
    if (!tmp) return;
    for (int i = 0; i < 120 && !g_pa_stopping; i++) {
        struct timespec t0;
        clock_gettime(CLOCK_MONOTONIC, &t0);
        int err = 0;
        if (cap_read(g_pa_stream, tmp, drain_bytes, &err) < 0) break;
        if (pa_ms_since(&t0) >= expected_ms * 0.7 && i > 0) break;
    }
    free(tmp);
}

/* ── pulse_recreate_stream — ricostruisce lo stream dopo un errore ───────────*/
static int pulse_recreate_stream(void) {
    if (g_pa_stopping) return 0;

    void *old = g_pa_stream;
    g_pa_stream = NULL;
    if (old) cap_free(old);
    if (g_pa_stopping) return 0;

    /* The same output if the user chose it; otherwise the default one, which
     * is another if the old one was unplugged: it is muted in its place. */
    char before[sizeof(g_sink_name)];
    memcpy(before, g_sink_name, sizeof(before));
    choose_monitor();
    if (!pulse_open_stream()) {
        g_pa_initialized = 0;
        return 0;
    }
    if (g_mute_render && strcmp(before, g_sink_name) != 0) {
        linux_restore_sink_mute();
        linux_mute_sink(g_sink_name[0] ? g_sink_name : "@DEFAULT_SINK@");
    }
    pulse_prime_stream();
    AE_LOG("[AudioEngine/Linux] Stream ricreato.\n");
    return 1;
}

/* ── pulse_start / pulse_read / pulse_stop ──────────────────────────────── */

static jboolean pulse_start(int sample_rate, int channels) {
    if (!load_libpulse() || !load_capture_api()) return JNI_FALSE;

    if (g_pa_stream) {
        cap_free(g_pa_stream);
        g_pa_stream = NULL;
    }

    g_pa_rate     = sample_rate;
    g_pa_channels = channels > 0 ? channels : 2;
    g_channels_req = g_pa_channels;   /* usato dal wrapper JNI */

    choose_monitor();

    g_pa_stopping  = 0;
    g_pa_reading   = 0;
    g_pa_err_streak = 0;

    if (!pulse_open_stream()) return JNI_FALSE;

    if (g_mute_render) linux_mute_sink(g_sink_name[0] ? g_sink_name : "@DEFAULT_SINK@");

    g_pa_initialized = 1;

    /* Svuota l'audio accumulato da pa_simple_new + setup del mute */
    pulse_prime_stream();

    AE_LOG("[AudioEngine/Linux] Started. %d ch, %d Hz, frag=%d frame (~%d ms), "
           "tetto %d ms, target %d ms, introspezione=%s, device: %s\n",
           g_pa_channels, g_pa_rate, g_pa_frag_frames,
           g_pa_frag_frames * 1000 / g_pa_rate,
           PA_BACKLOG_HARD_MS, PA_BACKLOG_TARGET_MS,
           fn_pa_simple_get_latency ? "si" : "NO (fallback bloccante)",
           g_monitor_name);
    return JNI_TRUE;
}

/* ── pulse_read ───────────────────────────────────────────────────────────────
 * Semantica allineata a wasapi_read:
 *   - restituisce il numero di FRAME scritti;
 *   - 0  = niente audio (il chiamante puo' iniettare il mic);
 *   - -1 = errore duro sullo stream.
 *
 * Costo per frame: una pa_simple_read, piu' una pa_simple_get_latency ogni
 * PA_LAT_SAMPLE_EVERY giri. La singola read bloccante e' anche cio' che da' il
 * passo al loop: il thread si parcheggia invece di girare a vuoto.
 * ───────────────────────────────────────────────────────────────────────────*/
static jint pulse_read(int16_t *buf, int num_frames) {
    if (!g_pa_initialized || !g_pa_stream || g_pa_stopping) return 0;
    if (!buf || num_frames <= 0) return 0;

    g_pa_reading = 1;
    __sync_synchronize();
    if (!g_pa_stream || g_pa_stopping) { g_pa_reading = 0; return 0; }

    if (cap_moved(g_pa_stream)) {
        AE_LOG("[AudioEngine/Linux] The default output changed: following it.\n");
        if (!pulse_recreate_stream()) { g_pa_reading = 0; return g_pa_stopping ? 0 : -1; }
    }

    /* ── 1. Campionamento dell'arretrato (raro) ─────────────────────────────*/
    int avail = -1;
    if (fn_pa_simple_get_latency) {
        if (g_mic_enabled) {
            /* Col mic attivo serve a ogni giro: e' l'unico modo di non restare
             * bloccati su un sistema muto e lasciar passare il microfono. */
            avail = pa_avail_frames();
        } else if (++g_pa_read_n >= PA_LAT_SAMPLE_EVERY) {
            g_pa_read_n = 0;
            avail = pa_avail_frames();
        }
    }

    if (avail >= 0) {
        const int target = g_pa_rate * PA_BACKLOG_TARGET_MS / 1000;
        const int margin = g_pa_rate * PA_BACKLOG_MARGIN_MS / 1000;
        const int hard   = g_pa_rate * PA_BACKLOG_HARD_MS   / 1000;

        if (avail >= g_pa_floor + hard) {
            /* Tetto duro: qui WASAPI sovrascriverebbe il ring. Above the
             * latency of the source only: that part is never backlog. */
            int cut = avail - g_pa_floor - target;
            double waited = pulse_discard_frames(cut);
            if (pulse_discard_waited(cut, waited))
                g_pa_floor = (avail - target > 0) ? avail - target : 0;
            g_pa_lat_min   = INT32_MAX;
            g_pa_lat_n     = 0;
            g_pa_prev_min  = -1;
            g_pa_drain     = 0;
            g_pa_drained   = 0;
        } else {
            /* Nothing left above the latency of the source: stop recovering,
             * or the reads would wait for audio and the stream run slow. */
            if (g_pa_drain > 0 && avail <= g_pa_floor + target) g_pa_drain = 0;
            if (avail < g_pa_lat_min) g_pa_lat_min = avail;
            if (++g_pa_lat_n >= PA_TRIM_WINDOW) {
                int m = g_pa_lat_min;
                /* Audio recovered during the window that lowered nothing:
                 * what is left is latency of the source, not audio waiting. */
                int drained = g_pa_drained;
                g_pa_drained = 0;
                if (drained > 0 && g_pa_prev_min >= 0 &&
                    m > g_pa_prev_min - drained / 2) {
                    g_pa_floor = (m - target > 0) ? m - target : 0;
                    g_pa_drain = 0;
                }
                /* A source that got faster lowers the floor at once. */
                if (m - target < g_pa_floor)
                    g_pa_floor = (m - target > 0) ? m - target : 0;
                AE_LOG("[AudioEngine/Linux] arretrato minimo su ~2 s: %d ms "
                       "(target %d ms, source %d ms)\n",
                       m * 1000 / g_pa_rate, PA_BACKLOG_TARGET_MS,
                       g_pa_floor * 1000 / g_pa_rate);
                /* Il minimo della finestra e' l'arretrato che non si riassorbe
                 * da solo: quella e' latenza, non fluttuazione. Only what is
                 * above the latency of the source is recovered, gradually. */
                int excess = m - (g_pa_floor + target);
                g_pa_drain = (excess > margin) ? excess : 0;
                if (g_pa_drain > 0)
                    AE_LOG("[AudioEngine/Linux] recupero %d ms di arretrato, "
                           "gradualmente\n", g_pa_drain * 1000 / g_pa_rate);
                g_pa_prev_min = m;
                g_pa_lat_min  = INT32_MAX;
                g_pa_lat_n    = 0;
            }
        }

        if (g_mic_enabled && avail <= 0) { g_pa_reading = 0; return 0; }
    }

    /* -- 2. Una sola read bloccante del chunk intero ----------------------------
     * While recovering backlog, k more frames go into the scratch and are
     * resampled into num_frames (ae_squeeze). */
    int k = 0;
    if (g_pa_drain > 0 && g_pa_scratch) {
        k = num_frames * PA_DRAIN_PERMILLE / 1000;
        if (k < 1) k = 1;
        if (k > g_pa_drain) k = g_pa_drain;
        if ((size_t)(num_frames + k) * (size_t)g_pa_frame_bytes > g_pa_scratch_sz) k = 0;
    }
    int16_t *dst = (k > 0) ? g_pa_scratch : buf;
    size_t bytes = (size_t)(num_frames + k) * (size_t)g_pa_frame_bytes;
    int err = 0;
    if (cap_read(g_pa_stream, dst, bytes, &err) < 0) {
        /* Not a failure when the default output changed: the next read follows it. */
        if (g_pa_stopping || cap_moved(g_pa_stream)) { g_pa_reading = 0; return 0; }
        g_pa_drain = 0;
        bytes = (size_t)num_frames * (size_t)g_pa_frame_bytes;

        const char *msg = fn_pa_strerror ? fn_pa_strerror(err) : "unknown";
        g_pa_err_streak++;
        /* Un errore isolato (sink cambiato, server riavviato) non deve uccidere
         * lo streaming: ricostruiamo lo stream e riproviamo una volta. */
        if (g_pa_err_streak <= 2 && pulse_recreate_stream()) {
            AE_LOG("[AudioEngine/Linux] read fallita (%s) — stream ricreato.\n", msg);
            err = 0;
            if (g_pa_stream &&
                cap_read(g_pa_stream, buf, bytes, &err) >= 0) {
                g_pa_err_streak = 0;
                g_pa_reading = 0;
                return (jint)num_frames;
            }
            if (cap_moved(g_pa_stream)) { g_pa_reading = 0; return 0; }
        }
        set_error("Capture failed: %s", msg);
        g_pa_reading = 0;
        return -1;
    }

    if (k > 0) {
        ae_squeeze(g_pa_scratch, num_frames + k, buf, num_frames, g_pa_channels);
        g_pa_drain   -= k;
        g_pa_drained += k;
    }
    g_pa_err_streak = 0;
    linux_probe_step(buf, num_frames * g_pa_channels);
    g_pa_reading = 0;
    return (jint)num_frames;
}

static void pulse_stop(void) {
    /* After a reopening that failed there is no stream, but the output can
     * still be muted. */
    if (!g_pa_initialized && !g_pa_stream && !g_pa_reading && !g_did_mute_sink) return;
    g_pa_stopping    = 1;
    g_pa_initialized = 0;
    __sync_synchronize();

    /* The read in progress can be opening the capture again on another output:
     * wait for it to give up. Leaving earlier would leave a capture, and a
     * muted output, that nobody stops. The limit is only for a sound server
     * that hangs. */
    for (int w = 0; g_pa_reading && w < 5000; w++) {
        if (w % 10 == 0) cap_wake();
        usleep(1000);
    }

    if (g_pa_stream) {
        cap_free(g_pa_stream);
        g_pa_stream = NULL;
    }
    if (g_pa_scratch) {
        free(g_pa_scratch);
        g_pa_scratch    = NULL;
        g_pa_scratch_sz = 0;
    }
    g_pa_err_streak = 0;
    linux_restore_sink_mute();
    g_pa_stopping = 0;
    AE_LOG("[AudioEngine/Linux] Stopped.\n");
}

/* ─────────────────────────────────────────────────────────────────────────────
 * Linux — Virtual microphone via null-sink PulseAudio/PipeWire.
 * Crea dinamicamente un sink "WFAS_VirtualMic"; le app (Discord, ecc.) possono
 * selezionare "WFAS_VirtualMic.monitor" come input microfono.
 * Su PipeWire in modalità compat i comandi pactl funzionano ugualmente.
 * ───────────────────────────────────────────────────────────────────────────*/

static int          g_vsink_module_id = -1;
static void        *g_vsink_play      = NULL;
static const char  *g_vsink_name      = OWN_MIC_SINK;

static int pactl_available(void) {
    return system("command -v pactl >/dev/null 2>&1") == 0;
}

static void unload_stale_vsinks(const char *sink_name) {
    char cmd[512];
    snprintf(cmd, sizeof(cmd),
        "for id in $(pactl list short modules 2>/dev/null | "
        "awk '/module-null-sink/ && /sink_name=%s/ {print $1}'); do "
        "pactl unload-module $id 2>/dev/null; done",
        sink_name);
    int rc = system(cmd);
    (void)rc;
}

static int run_pactl_load(const char *sink_name, int rate, int channels) {
    char cmd[640];
    snprintf(cmd, sizeof(cmd),
        "pactl load-module module-null-sink "
        "sink_name=%s rate=%d channels=%d "
        "sink_properties=device.description=WiFi_Audio_Streaming_Virtual_Mic "
        "2>/dev/null",
        sink_name, rate, channels);
    FILE *fp = popen(cmd, "r");
    if (!fp) return -1;
    char line[64] = {0};
    if (!fgets(line, sizeof(line), fp)) { pclose(fp); return -1; }
    pclose(fp);
    int id = atoi(line);
    return id > 0 ? id : -1;
}

static void run_pactl_unload(int id) {
    if (id < 0) return;
    char cmd[128];
    snprintf(cmd, sizeof(cmd), "pactl unload-module %d 2>/dev/null", id);
    int rc = system(cmd);
    (void)rc;
}

static jboolean linux_vsink_create(int sample_rate, int channels) {
    if (g_vsink_play != NULL) return JNI_TRUE;
    if (!load_libpulse()) return JNI_FALSE;

    if (!pactl_available()) {
        set_error("'pactl' not found. Install pulseaudio-utils (or pipewire-pulse) for the virtual microphone.");
        return JNI_FALSE;
    }

    unload_stale_vsinks(g_vsink_name);

    int id = run_pactl_load(g_vsink_name, sample_rate, channels);
    if (id < 0) {
        set_error("Could not create PulseAudio/PipeWire null-sink (pactl returned an error).");
        return JNI_FALSE;
    }
    g_vsink_module_id = id;

    pa_sample_spec_t ss;
    ss.format   = PA_SAMPLE_S16LE;
    ss.rate     = (uint32_t)sample_rate;
    ss.channels = (uint8_t)channels;

    int error = 0;
    g_vsink_play = fn_pa_simple_new(
        NULL, "WFAS Virtual Mic", PA_STREAM_PLAYBACK,
        g_vsink_name, "Mic feed",
        &ss, NULL, NULL, &error);
    if (!g_vsink_play) {
        const char *msg = fn_pa_strerror ? fn_pa_strerror(error) : "unknown";
        set_error("pa_simple_new(playback) failed: %s", msg);
        run_pactl_unload(g_vsink_module_id);
        g_vsink_module_id = -1;
        return JNI_FALSE;
    }

    AE_LOG("[AudioEngine/Linux] Virtual sink created: %s (module id %d)\n",
            g_vsink_name, g_vsink_module_id);
    return JNI_TRUE;
}

static void linux_vsink_destroy(void) {
    if (g_vsink_play) {
        fn_pa_simple_free(g_vsink_play);
        g_vsink_play = NULL;
    }
    if (g_vsink_module_id >= 0) {
        run_pactl_unload(g_vsink_module_id);
        AE_LOG("[AudioEngine/Linux] Virtual sink removed (module id %d).\n",
                g_vsink_module_id);
        g_vsink_module_id = -1;
    }
}

static jboolean linux_vsink_write(const int16_t *pcm, int num_samples) {
    if (!g_vsink_play || !pcm || num_samples <= 0) return JNI_FALSE;
    int error = 0;
    size_t bytes = (size_t)num_samples * sizeof(int16_t);
    if (fn_pa_simple_write(g_vsink_play, pcm, bytes, &error) < 0) {
        const char *msg = fn_pa_strerror ? fn_pa_strerror(error) : "unknown";
        set_error("pa_simple_write failed: %s", msg);
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

/* ═══════════════════════════════════════════════════════════════════════════
 *  macOS — stub C: l'implementazione reale è in audio_engine_mac.m
 * ═══════════════════════════════════════════════════════════════════════════*/
#elif defined(__APPLE__)

#include <stdarg.h>

/* Dichiarazioni forward: implementate in audio_engine_mac.m */
extern jboolean mac_engine_start(int sample_rate, int channels, int buffer_frames);
extern jint     mac_engine_read(int16_t *out_buf, int num_stereo_samples);
extern void     mac_engine_stop(void);
extern int      mac_engine_state(void);
extern void     mac_engine_get_error(char *buf, int buf_size);
extern float    mac_get_system_volume(void);
extern void     mac_set_system_volume(float volume);

#else
#   include <stdarg.h>
#   warning "Piattaforma non supportata — AudioEngine restituirà sempre errore."
#endif


/* ═══════════════════════════════════════════════════════════════════════════
 *  Funzioni JNI esportate (stesso ABI su tutti gli OS)
 * ═══════════════════════════════════════════════════════════════════════════*/

/*
 * Determina il nome della funzione JNI a partire dal nome della classe Kotlin.
 * La classe Kotlin sarà:  AudioEngine  (top-level, nessun package nell'app corrente)
 * Stringa mangled:        Java_AudioEngine_nativeXxx
 */

JNIEXPORT jboolean JNICALL
Java_AudioEngine_nativeStart(JNIEnv *env, jobject thiz,
        jint sample_rate, jint channels, jint buffer_frames, jboolean mute_render) {
    (void)env; (void)thiz;
    g_last_error[0] = '\0';
    g_mute_render = (mute_render == JNI_TRUE) ? 1 : 0;
    g_channels_req = ((int)channels > 0) ? (int)channels : 2;

#if defined(_WIN32)
    return wasapi_start((int)sample_rate, (int)channels);
#elif defined(__linux__)
    return pulse_start((int)sample_rate, (int)channels);
#elif defined(__APPLE__)
    return mac_engine_start((int)sample_rate, (int)channels, (int)buffer_frames);
#else
    set_error("Unsupported platform");
    return JNI_FALSE;
#endif
}

/*
 * nativeSelectCaptureDevice: the output to capture from the next start, by the
 * id that nativeListCaptureDevices (Windows) or the sound server (Linux: the
 * name of the sink) gives it; null or empty = automatic. False if it cannot be
 * one: a start with an id cut short could take another device.
 */
JNIEXPORT jboolean JNICALL
Java_AudioEngine_nativeSelectCaptureDevice(JNIEnv *env, jobject thiz, jstring id) {
    (void)thiz;
#if defined(_WIN32)
    g_capture_id[0] = L'\0';
    if (!id) return JNI_TRUE;
    jsize n = (*env)->GetStringLength(env, id);
    if (n >= (jsize)(sizeof(g_capture_id) / sizeof(g_capture_id[0]))) return JNI_FALSE;
    (*env)->GetStringRegion(env, id, 0, n, (jchar *)g_capture_id);
    g_capture_id[n] = L'\0';
    return JNI_TRUE;
#elif defined(__linux__)
    g_capture_id[0] = '\0';
    if (!id) return JNI_TRUE;
    const char *u = (*env)->GetStringUTFChars(env, id, NULL);
    if (!u) return JNI_FALSE;
    int fits = strlen(u) < sizeof(g_capture_id);
    if (fits) strcpy(g_capture_id, u);
    (*env)->ReleaseStringUTFChars(env, id, u);
    return fits ? JNI_TRUE : JNI_FALSE;
#else
    /* macOS captures the audio of the whole system. */
    (void)env;
    return id ? JNI_FALSE : JNI_TRUE;
#endif
}

/* Why the capture ended, for whoever would open it again. 0: try again for a
 * while. 1: the user ended it from the system, it must stay so. 2: there is no
 * display to capture from. 3: the display is asleep or locked. In the last two
 * it can only wait. Only macOS tells: 0 elsewhere. */
JNIEXPORT jint JNICALL
Java_AudioEngine_nativeCaptureState(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
#if defined(__APPLE__)
    return (jint)mac_engine_state();
#else
    return 0;
#endif
}

/* The outputs in use, three strings each: id, name, "1" for the default one.
 * null where this library does not list them (Linux: the app asks pactl). */
JNIEXPORT jobjectArray JNICALL
Java_AudioEngine_nativeListCaptureDevices(JNIEnv *env, jobject thiz) {
    (void)thiz;
#if defined(_WIN32)
    jobjectArray result = NULL;
    IMMDeviceEnumerator *enumerator = NULL;
    IMMDeviceCollection *collection = NULL;
    IMMDevice *default_dev = NULL;
    wchar_t *default_id = NULL;
    HRESULT com = CoInitializeEx(NULL, COINIT_MULTITHREADED);
    if (FAILED(com) && com != RPC_E_CHANGED_MODE) return NULL;

    jclass string_class = (*env)->FindClass(env, "java/lang/String");
    if (string_class &&
        SUCCEEDED(CoCreateInstance(&CLSID_MMDeviceEnumerator_local, NULL, CLSCTX_ALL,
                                   &IID_IMMDeviceEnumerator_local, (void **)&enumerator)) &&
        SUCCEEDED(IMMDeviceEnumerator_EnumAudioEndpoints(
            enumerator, eRender, DEVICE_STATE_ACTIVE, &collection)) && collection) {
        if (SUCCEEDED(IMMDeviceEnumerator_GetDefaultAudioEndpoint(enumerator, eRender, eConsole, &default_dev)) && default_dev)
            IMMDevice_GetId(default_dev, &default_id);
        UINT count = 0;
        IMMDeviceCollection_GetCount(collection, &count);
        result = (*env)->NewObjectArray(env, (jsize)count * 3, string_class, NULL);
        for (UINT i = 0; result && i < count; i++) {
            IMMDevice *dev = NULL;
            wchar_t *dev_id = NULL;
            IPropertyStore *props = NULL;
            PROPVARIANT pv;
            PropVariantInit(&pv);
            if (FAILED(IMMDeviceCollection_Item(collection, i, &dev)) || !dev) continue;
            if (SUCCEEDED(IMMDevice_GetId(dev, &dev_id)) && dev_id) {
                const wchar_t *name = dev_id;
                if (SUCCEEDED(IMMDevice_OpenPropertyStore(dev, STGM_READ, &props)) && props &&
                    SUCCEEDED(IPropertyStore_GetValue(props, &PKEY_Device_FriendlyName_local, &pv)) &&
                    pv.vt == VT_LPWSTR && pv.pwszVal) name = pv.pwszVal;
                const wchar_t *text[3] = { dev_id, name,
                    (default_id && wcscmp(default_id, dev_id) == 0) ? L"1" : L"" };
                for (int k = 0; k < 3; k++) {
                    jstring js = (*env)->NewString(env, (const jchar *)text[k], (jsize)wcslen(text[k]));
                    if (!js) break;
                    (*env)->SetObjectArrayElement(env, result, (jsize)i * 3 + k, js);
                    (*env)->DeleteLocalRef(env, js);
                }
            }
            PropVariantClear(&pv);
            if (props) IUnknown_Release((IUnknown *)props);
            if (dev_id) CoTaskMemFree(dev_id);
            IUnknown_Release((IUnknown *)dev);
        }
    }
    if (default_id) CoTaskMemFree(default_id);
    if (default_dev) IUnknown_Release((IUnknown *)default_dev);
    if (collection) IUnknown_Release((IUnknown *)collection);
    if (enumerator) IUnknown_Release((IUnknown *)enumerator);
    if (SUCCEEDED(com)) CoUninitialize();
    return result;
#else
    (void)env;
    return NULL;
#endif
}

/*
 * nativeRead — riempie outBuf con `numSamples` campioni int16 interleaved (L,R,L,R,...).
 * `numSamples` è il numero totale di short (= frame_stereo * 2).
 * Restituisce il numero di short effettivamente scritti (0 = silenzio/timeout, -1 = errore).
 */
JNIEXPORT jint JNICALL
Java_AudioEngine_nativeRead(JNIEnv *env, jobject thiz,
        jshortArray out_buf, jint num_samples) {
    (void)thiz;

    jshort *buf = (*env)->GetShortArrayElements(env, out_buf, NULL);
    if (!buf) {
        set_error("GetShortArrayElements returned NULL");
        return -1;
    }

    jint result = 0;
    int stereo_frames = (int)num_samples / 2;
    (void)stereo_frames;   /* usato solo dai rami Windows/macOS */

#if defined(_WIN32)
    {
        jint got = wasapi_read((int16_t *)buf, stereo_frames);
        result = (got < 0) ? -1 : got * 2;
    }
#elif defined(__linux__)
    /* Semantica allineata a Windows: pulse_read torna i FRAME scritti, anche
     * parziali; 0 = niente audio entro il timeout (il ramo mic sotto puo'
     * comunque iniettare il microfono); -1 = errore duro sullo stream.
     * Il numero di frame richiesti usa i canali reali dello stream invece di
     * assumere stereo. */
    {
        int ch = (g_channels_req > 0) ? g_channels_req : 2;
        int frames_req = (int)num_samples / ch;
        jint got = pulse_read((int16_t *)buf, frames_req);
        result = (got < 0) ? -1 : got * ch;
    }
#elif defined(__APPLE__)
    {
        jint got = mac_engine_read((int16_t *)buf, stereo_frames);
        result = (got < 0) ? -1 : got * 2;
    }
#else
    set_error("Unsupported platform");
    result = -1;
#endif

    if (result > 0) {
        mic_mix_into((int16_t *)buf, (int)result);
    } else if (result == 0 && g_mic_enabled) {
        mic_lock();
        int avail = (g_mic_ring_w - g_mic_ring_r + MIC_RING_CAP_SAMPLES) % MIC_RING_CAP_SAMPLES;
        mic_unlock();
        if (avail > 0) {
            memset(buf, 0, (size_t)num_samples * sizeof(jshort));
            mic_mix_into((int16_t *)buf, (int)num_samples);
            result = num_samples;
        }
    }

#if defined(_WIN32) || defined(__APPLE__)
    if (result > 0 && g_channels_req == 1) {
        int16_t *s = (int16_t *)buf;
        int frames = (int)result / 2;
        int i;
        for (i = 0; i < frames; i++) {
            int32_t l = (int32_t)s[i * 2];
            int32_t r = (int32_t)s[i * 2 + 1];
            s[i] = (int16_t)((l + r) / 2);
        }
        result = frames;
    }
#endif

    (*env)->ReleaseShortArrayElements(env, out_buf, buf, 0);
    return result;
}

JNIEXPORT void JNICALL
Java_AudioEngine_nativeStop(JNIEnv *env, jobject thiz) {
(void)env; (void)thiz;

#if defined(_WIN32)
wasapi_stop();
#elif defined(__linux__)
pulse_stop();
#elif defined(__APPLE__)
mac_engine_stop();
#else
(void)0;
#endif
}

JNIEXPORT jstring JNICALL
Java_AudioEngine_nativeGetError(JNIEnv *env, jobject thiz) {
    (void)thiz;

#if defined(__APPLE__)
    mac_engine_get_error(g_last_error, sizeof(g_last_error));
#endif

    return (*env)->NewStringUTF(env, g_last_error);
}

JNIEXPORT jboolean JNICALL
Java_AudioEngine_nativeMicSetMixEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    (void)env; (void)thiz;
    g_mic_enabled = (enabled == JNI_TRUE) ? 1 : 0;
    if (!g_mic_enabled) mic_ring_reset();
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_AudioEngine_nativeMicSetVolume(JNIEnv *env, jobject thiz, jfloat volume) {
(void)env; (void)thiz;
float v = (float)volume;
if (v < 0.0f) v = 0.0f;
if (v > 4.0f) v = 4.0f;
g_mic_volume = v;
}

JNIEXPORT jint JNICALL
Java_AudioEngine_nativeMicPushPcm(JNIEnv *env, jobject thiz, jshortArray pcm, jint num_samples) {
    (void)thiz;
    if (pcm == NULL) return 0;
    if (!g_mic_enabled) return 0;
    jshort *buf = (*env)->GetShortArrayElements(env, pcm, NULL);
    if (!buf) return 0;
    int n = (int)num_samples;
    if (n < 0) n = 0;
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (n > (int)len) n = (int)len;
    mic_ring_push((const int16_t *)buf, n);
    (*env)->ReleaseShortArrayElements(env, pcm, buf, JNI_ABORT);
    return (jint)n;
}

JNIEXPORT jboolean JNICALL
Java_AudioEngine_nativeVirtualSinkCreate(JNIEnv *env, jobject thiz, jint sample_rate, jint channels) {
    (void)env; (void)thiz;
    g_last_error[0] = '\0';
#if defined(__linux__)
    return linux_vsink_create((int)sample_rate, (int)channels);
#else
    (void)sample_rate; (void)channels;
    set_error("Virtual sink creation is only supported on Linux (PulseAudio/PipeWire).");
    return JNI_FALSE;
#endif
}

JNIEXPORT void JNICALL
Java_AudioEngine_nativeVirtualSinkDestroy(JNIEnv *env, jobject thiz) {
(void)env; (void)thiz;
#if defined(__linux__)
linux_vsink_destroy();
#endif
}

JNIEXPORT jint JNICALL
Java_AudioEngine_nativeVirtualSinkWrite(JNIEnv *env, jobject thiz, jshortArray pcm, jint num_samples) {
    (void)thiz;
#if defined(__linux__)
    if (pcm == NULL) return -1;
    jshort *buf = (*env)->GetShortArrayElements(env, pcm, NULL);
    if (!buf) return -1;
    int n = (int)num_samples;
    if (n < 0) n = 0;
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (n > (int)len) n = (int)len;
    jboolean ok = linux_vsink_write((const int16_t *)buf, n);
    (*env)->ReleaseShortArrayElements(env, pcm, buf, JNI_ABORT);
    return (ok == JNI_TRUE) ? (jint)n : -1;
#else
    (void)env; (void)pcm; (void)num_samples;
    return -1;
#endif
}

JNIEXPORT jstring JNICALL
Java_AudioEngine_nativeVirtualSinkName(JNIEnv *env, jobject thiz) {
    (void)thiz;
#if defined(__linux__)
    if (g_vsink_module_id >= 0 && g_vsink_play != NULL)
        return (*env)->NewStringUTF(env, g_vsink_name);
    return (*env)->NewStringUTF(env, "");
#else
    return (*env)->NewStringUTF(env, "");
#endif
}

JNIEXPORT jboolean JNICALL
Java_AudioEngine_nativeMicSinkOpen(JNIEnv *env, jobject thiz, jstring device_name, jint sample_rate, jint channels) {
    (void)thiz;
    g_last_error[0] = '\0';
#if defined(_WIN32)
    wchar_t wname[256];
    wname[0] = L'\0';
    if (device_name != NULL) {
        const jchar *jc = (*env)->GetStringChars(env, device_name, NULL);
        jsize jl = (*env)->GetStringLength(env, device_name);
        int copy = (jl < 255) ? (int)jl : 255;
        for (int i = 0; i < copy; i++) wname[i] = (wchar_t)jc[i];
        wname[copy] = L'\0';
        (*env)->ReleaseStringChars(env, device_name, jc);
    }
    return wasapi_sink_open(wname[0] ? wname : NULL, (int)sample_rate, (int)channels);
#else
    (void)env; (void)device_name; (void)sample_rate; (void)channels;
    set_error("WASAPI MicSink is only supported on Windows.");
    return JNI_FALSE;
#endif
}

JNIEXPORT jint JNICALL
Java_AudioEngine_nativeMicSinkWrite(JNIEnv *env, jobject thiz, jshortArray pcm, jint num_samples) {
    (void)thiz;
#if defined(_WIN32)
    if (pcm == NULL) return -1;
    jshort *buf = (*env)->GetShortArrayElements(env, pcm, NULL);
    if (!buf) return -1;
    int n = (int)num_samples;
    if (n < 0) n = 0;
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (n > (int)len) n = (int)len;
    int pushed = wasapi_sink_push((const int16_t *)buf, n);
    (*env)->ReleaseShortArrayElements(env, pcm, buf, JNI_ABORT);
    return (jint)pushed;
#else
    (void)env; (void)pcm; (void)num_samples;
    return -1;
#endif
}

JNIEXPORT void JNICALL
Java_AudioEngine_nativeMicSinkClose(JNIEnv *env, jobject thiz) {
(void)env; (void)thiz;
#if defined(_WIN32)
wasapi_sink_close_internal();
#endif
}

JNIEXPORT jstring JNICALL
Java_AudioEngine_nativeMicSinkDeviceName(JNIEnv *env, jobject thiz) {
    (void)thiz;
#if defined(_WIN32)
    return (*env)->NewStringUTF(env, g_ws.device_name[0] ? g_ws.device_name : "");
#else
    return (*env)->NewStringUTF(env, "");
#endif
}


JNIEXPORT jfloat JNICALL
Java_AudioEngine_nativeGetSystemVolume(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
#if defined(__APPLE__)
    return (jfloat)mac_get_system_volume();
#else
    return -1.0f;
#endif
}

JNIEXPORT void JNICALL
Java_AudioEngine_nativeSetSystemVolume(JNIEnv *env, jobject thiz, jfloat volume) {
(void)env; (void)thiz;
#if defined(__APPLE__)
mac_set_system_volume((float)volume);
#endif
}

JNIEXPORT void JNICALL
Java_AudioEngine_nativeSetDebug(JNIEnv *env, jobject thiz, jboolean enabled) {
(void)env; (void)thiz;
g_debug = enabled ? 1 : 0;
}
