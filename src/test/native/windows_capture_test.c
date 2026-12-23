/* SPDX-License-Identifier: EUPL-1.2-or-later
 * Test DLL only. Build this translation unit instead of audio_engine.c.
 * Exercise the real callback and WASAPI teardown without sleeping the host. */
#include "../../main/native/audio_engine.c"

static int fault;
static HRESULT STDMETHODCALLTYPE packet(IAudioCaptureClient *self, UINT32 *size) {
    *size = 1;
    return fault == 0 ? AUDCLNT_E_DEVICE_INVALIDATED : S_OK;
}
static HRESULT STDMETHODCALLTYPE buffer(IAudioCaptureClient *self, BYTE **data,
        UINT32 *frames, DWORD *flags, UINT64 *position, UINT64 *qpc) {
    *data = NULL;
    *frames = 1;
    *flags = AUDCLNT_BUFFERFLAGS_SILENT;
    return fault == 1 ? AUDCLNT_E_DEVICE_INVALIDATED : S_OK;
}
static HRESULT STDMETHODCALLTYPE release_buffer(IAudioCaptureClient *self, UINT32 frames) {
    return fault == 2 ? AUDCLNT_E_DEVICE_INVALIDATED : S_OK;
}

/* Run before the real session starts. A failed release must override even a
 * full buffer, whereas a valid SILENT packet must return a complete frame. */
JNIEXPORT jboolean JNICALL Java_WindowsLoopbackCheck_checkErrors(JNIEnv *env, jobject self) {
    IAudioCaptureClientVtbl methods = {
        .GetNextPacketSize = packet, .GetBuffer = buffer, .ReleaseBuffer = release_buffer
    };
    IAudioCaptureClient fake = {&methods};
    int16_t samples[2] = {1, 1};
    g_capture_client = &fake;
    g_src_rate = g_rate_req;
    g_initialized = 1;
    g_next_check = ~0ULL;
    int ok = 1;
    for (fault = 0; fault < 4; ++fault) {
        int result = wasapi_read(samples, 1);
        if (result != (fault == 3 ? 1 : -1)) ok = 0;
    }
    g_initialized = 0;
    g_capture_client = NULL;
    win_mmcss_leave();
    return ok && !samples[0] && !samples[1];
}

/* Simulate the default changing between polls without touching OS settings. */
JNIEXPORT void JNICALL Java_WindowsLoopbackCheck_defaultChanged(JNIEnv *env, jobject self) {
    (void)env; (void)self;
    CoTaskMemFree(g_default_id);
    g_default_id = NULL;
    g_next_check = 0;
}

JNIEXPORT void JNICALL Java_WindowsLoopbackCheck_resume(JNIEnv *env, jobject self) {
    (void)env; (void)self;
    capture_power_event(NULL, PBT_APMRESUMEAUTOMATIC, NULL);
    capture_power_event(NULL, PBT_APMRESUMESUSPEND, NULL);
}
