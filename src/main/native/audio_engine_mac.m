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
 * audio_engine_mac.m
 *
 * macOS implementation of the audio capture engine for WiFi Audio Streaming.
 * Uses ScreenCaptureKit (available from macOS 12.3+) to capture system audio
 * without installing virtual drivers like BlackHole.
 *
 * ScreenCaptureKit is not available as a pure C API: it requires Objective-C
 * (or Swift). This .m file is compiled with clang as Objective-C and linked
 * together with audio_engine.c into the same shared library.
 *
 * Data Flow:
 * SCStream -> delegate callback -> lock-free ring buffer -> mac_engine_read()
 *
 * Compatibility:
 * - macOS 13+ (Ventura): Stable ScreenCaptureKit
 * - macOS 12.3+: ScreenCaptureKit available but API slightly different
 * - macOS < 12.3: fallback to CoreAudio aggregate device (BlackHole only)
 */

#import <Foundation/Foundation.h>
#import <ScreenCaptureKit/ScreenCaptureKit.h>
#import <AVFoundation/AVFoundation.h>
#import <CoreAudio/CoreAudio.h>
#import <AudioToolbox/AudioServices.h>
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <pthread.h>

/* ─────────────────────────────────────────────────────────────────────────────
 * Ring buffer per il trasferimento lock-free tra callback e thread di lettura.
 * Capacità = 4 secondi di audio stereo 48kHz int16 = 4 * 48000 * 2 * 2 = 768 KB
 * ───────────────────────────────────────────────────────────────────────────*/

#define RING_CAPACITY (1 << 20)   /* 1 MB, potenza di 2 per la maschera */
#define RING_MASK     (RING_CAPACITY - 1)

typedef struct {
    int16_t  buf[RING_CAPACITY / sizeof(int16_t)];
    volatile uint64_t write_pos;
    volatile uint64_t read_pos;
} RingBuffer;

static RingBuffer *g_ring = NULL;

static void ring_write(const int16_t *src, size_t n_shorts) {
    if (!g_ring) return;
    size_t cap_shorts = RING_CAPACITY / sizeof(int16_t);
    uint64_t wp = g_ring->write_pos;
    for (size_t i = 0; i < n_shorts; i++) {
        g_ring->buf[(wp + i) & (cap_shorts - 1)] = src[i];
    }
    __atomic_store_n(&g_ring->write_pos, wp + n_shorts, __ATOMIC_RELEASE);
}

/* -- Gradual backlog recovery ------------------------------------------------
 * When the reading thread is late (a heavy game), audio queues in the ring.
 * It used to be cut at once above 10 reads (~100 ms): an audible gap. Now,
 * above RING_DRAIN_START reads of backlog, a read takes 1% more audio and
 * resamples it (mac_squeeze, the same as ae_squeeze in audio_engine.c): 17
 * cents of pitch for a few seconds, no gap, until it is under
 * RING_DRAIN_STOP reads. Only above RING_HARD reads (~300 ms) is it cut. */
#define RING_DRAIN_START   4
#define RING_DRAIN_STOP    2
#define RING_HARD         30
#define RING_DRAIN_PERMILLE 10
static int      g_ring_draining = 0;
static int16_t *g_ring_scratch  = NULL;
static size_t   g_ring_scratch_shorts = 0;

static void mac_squeeze(const int16_t *in, int in_frames,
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

static int ring_read(int16_t *dst, size_t n_shorts) {
    if (!g_ring) return 0;
    uint64_t rp = g_ring->read_pos;
    uint64_t wp = __atomic_load_n(&g_ring->write_pos, __ATOMIC_ACQUIRE);
    uint64_t available = wp - rp;
    if (available < n_shorts) return 0;

    size_t cap_shorts = RING_CAPACITY / sizeof(int16_t);
    if (available > (uint64_t)n_shorts * RING_HARD) {
        /* Emergency only: as far behind as this, the gap is the lesser evil. */
        rp = wp - (uint64_t)n_shorts * 2;
        available = wp - rp;
        g_ring_draining = 0;
    }

    if (!g_ring_draining && available > (uint64_t)n_shorts * RING_DRAIN_START)
        g_ring_draining = 1;
    else if (g_ring_draining && available < (uint64_t)n_shorts * RING_DRAIN_STOP)
        g_ring_draining = 0;

    int frames = (int)(n_shorts / 2);
    int k = g_ring_draining ? frames * RING_DRAIN_PERMILLE / 1000 : 0;
    if (g_ring_draining && k < 1) k = 1;
    size_t in_shorts = n_shorts + (size_t)k * 2;
    if (k > 0 && (available < in_shorts || frames < 2)) k = 0;
    if (k > 0 && in_shorts > g_ring_scratch_shorts) {
        int16_t *p = (int16_t *)realloc(g_ring_scratch, in_shorts * sizeof(int16_t));
        if (p) { g_ring_scratch = p; g_ring_scratch_shorts = in_shorts; } else k = 0;
    }

    if (k > 0) {
        for (size_t i = 0; i < in_shorts; i++) {
            g_ring_scratch[i] = g_ring->buf[(rp + i) & (cap_shorts - 1)];
        }
        mac_squeeze(g_ring_scratch, frames + k, dst, frames, 2);
        __atomic_store_n(&g_ring->read_pos, rp + in_shorts, __ATOMIC_RELEASE);
        return 1;
    }

    for (size_t i = 0; i < n_shorts; i++) {
        dst[i] = g_ring->buf[(rp + i) & (cap_shorts - 1)];
    }
    __atomic_store_n(&g_ring->read_pos, rp + n_shorts, __ATOMIC_RELEASE);
    return 1;
}

static void ring_reset(void) {
    g_ring_draining = 0;
    if (!g_ring) return;
    uint64_t wp = __atomic_load_n(&g_ring->write_pos, __ATOMIC_ACQUIRE);
    __atomic_store_n(&g_ring->read_pos, wp, __ATOMIC_RELEASE);
}

/* ─────────────────────────────────────────────────────────────────────────────
 * Stato globale macOS
 * ───────────────────────────────────────────────────────────────────────────*/

static char       g_mac_error[512]  = {0};
static int        g_mac_initialized = 0;
static int        g_mac_channels    = 2;
static int        g_mac_sample_rate = 48000;

/* SCStream e delegate sono oggetti ObjC — li teniamo come puntatori void
 * per evitare di includere ScreenCaptureKit.h nel file C principale. */
static __strong id g_stream   = nil;
static __strong id g_delegate = nil;

/* Semaforo per attendere che SCShareableContent sia disponibile (async API) */
static dispatch_semaphore_t g_sema = NULL;
static int g_sema_result = 0;

static void mac_set_error(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(g_mac_error, sizeof(g_mac_error), fmt, ap);
    va_end(ap);
    fprintf(stderr, "[AudioEngine/macOS] %s\n", g_mac_error);
}

/* ─────────────────────────────────────────────────────────────────────────────
 * Delegate di SCStream
 * ───────────────────────────────────────────────────────────────────────────*/

API_AVAILABLE(macos(12.3))
@interface WFASStreamDelegate : NSObject <SCStreamOutput, SCStreamDelegate>
@property (nonatomic, assign) int targetChannels;
@property (nonatomic, assign) int targetSampleRate;
@end

@implementation WFASStreamDelegate

- (void)stream:(SCStream *)stream
didOutputSampleBuffer:(CMSampleBufferRef)sampleBuffer
        ofType:(SCStreamOutputType)type {

    if (type != SCStreamOutputTypeAudio) return;
    if (!CMSampleBufferIsValid(sampleBuffer)) return;

    CMFormatDescriptionRef desc = CMSampleBufferGetFormatDescription(sampleBuffer);
    const AudioStreamBasicDescription *asbd =
            CMAudioFormatDescriptionGetStreamBasicDescription(desc);
    if (!asbd) return;

    CMBlockBufferRef blockBuf = CMSampleBufferGetDataBuffer(sampleBuffer);
    if (!blockBuf) return;

    size_t total_bytes = 0;
    char  *dataPtr     = NULL;
    OSStatus st = CMBlockBufferGetDataPointer(blockBuf, 0, NULL, &total_bytes, &dataPtr);
    if (st != kCMBlockBufferNoErr || !dataPtr || total_bytes == 0) return;

    /*
     * ScreenCaptureKit consegna PCM Float32 interleaved o non-interleaved
     * a seconda della versione di macOS. Il formato effettivo è descritto
     * nell'ASBD del sample buffer.
     *
     * Convertiamo tutto in int16 stereo interleaved per il ring buffer.
     */

    int src_ch      = (int)asbd->mChannelsPerFrame;
    int is_float    = (asbd->mFormatFlags & kAudioFormatFlagIsFloat) != 0;
    int is_packed   = (asbd->mFormatFlags & kAudioFormatFlagIsPacked) != 0;
    int is_non_int  = (asbd->mFormatFlags & kAudioFormatFlagIsNonInterleaved) != 0;

    uint32_t bytes_per_frame = asbd->mBytesPerFrame;
    uint32_t bits_per_ch     = asbd->mBitsPerChannel;
    double   src_sr          = asbd->mSampleRate;

    static int s_logged_fmt = 0;
    if (!s_logged_fmt) {
        fprintf(stderr,
                "[AudioEngine/macOS] ASBD: sr=%.0f ch=%d bpc=%u bpf=%u flags=0x%x float=%d packed=%d non_int=%d\n",
                src_sr, src_ch, bits_per_ch, bytes_per_frame,
                asbd->mFormatFlags, is_float, is_packed, is_non_int);
        s_logged_fmt = 1;
    }

    if ((int)src_sr != g_mac_sample_rate && (int)src_sr != 0) {
        static int s_warned_sr = 0;
        if (!s_warned_sr) {
            fprintf(stderr,
                    "[AudioEngine/macOS] WARNING: source sample rate %.0f != requested %d. "
                    "Audio will sound wrong (chipmunk/slow).\n",
                    src_sr, g_mac_sample_rate);
            s_warned_sr = 1;
        }
    }

    if (bytes_per_frame == 0) return;

    size_t num_frames;
    if (is_non_int) {
        num_frames = total_bytes / bytes_per_frame / (src_ch > 0 ? src_ch : 1);
    } else {
        num_frames = total_bytes / bytes_per_frame;
    }
    if (num_frames == 0) return;

    int16_t *tmp = (int16_t *)malloc(num_frames * 2 * sizeof(int16_t));
    if (!tmp) return;

    if (is_float && !is_non_int) {
        float *fp = (float *)dataPtr;
        for (size_t f = 0; f < num_frames; f++) {
            float l = fp[f * src_ch];
            float r = (src_ch >= 2) ? fp[f * src_ch + 1] : l;
            int32_t li = (int32_t)(l * 32768.0f);
            int32_t ri = (int32_t)(r * 32768.0f);
            if (li >  32767) li =  32767; if (li < -32768) li = -32768;
            if (ri >  32767) ri =  32767; if (ri < -32768) ri = -32768;
            tmp[f * 2]     = (int16_t)li;
            tmp[f * 2 + 1] = (int16_t)ri;
        }
    } else if (!is_float && is_packed) {
        /* PCM 16-bit packed interleaved */
        int16_t *sp = (int16_t *)dataPtr;
        for (size_t f = 0; f < num_frames; f++) {
            tmp[f * 2]     = sp[f * src_ch];
            tmp[f * 2 + 1] = (src_ch >= 2) ? sp[f * src_ch + 1] : sp[f * src_ch];
        }
    } else if (is_float && is_non_int) {
        AudioBufferList *abl = NULL;
        CMBlockBufferRef bbRetained = NULL;
        size_t ablSize = 0;

        st = CMSampleBufferGetAudioBufferListWithRetainedBlockBuffer(
                sampleBuffer,
                &ablSize,
                NULL, 0,
                kCFAllocatorDefault, kCFAllocatorDefault,
                kCMSampleBufferFlag_AudioBufferList_Assure16ByteAlignment,
                &bbRetained);

        if (st == kCMBlockBufferNoErr) {
            abl = (AudioBufferList *)malloc(ablSize);
            st  = CMSampleBufferGetAudioBufferListWithRetainedBlockBuffer(
                    sampleBuffer,
                    &ablSize,
                    abl, ablSize,
                    kCFAllocatorDefault, kCFAllocatorDefault,
                    kCMSampleBufferFlag_AudioBufferList_Assure16ByteAlignment,
                    &bbRetained);
        }

        if (st == kCMBlockBufferNoErr && abl && abl->mNumberBuffers >= 1) {
            float *ch0 = (float *)abl->mBuffers[0].mData;
            float *ch1 = (abl->mNumberBuffers >= 2)
                    ? (float *)abl->mBuffers[1].mData
                    : ch0;
            size_t frames_abl = abl->mBuffers[0].mDataByteSize / sizeof(float);
            if (frames_abl < num_frames) num_frames = frames_abl;
            for (size_t f = 0; f < num_frames; f++) {
                int32_t li = (int32_t)(ch0[f] * 32768.0f);
                int32_t ri = (int32_t)(ch1[f] * 32768.0f);
                if (li >  32767) li =  32767; if (li < -32768) li = -32768;
                if (ri >  32767) ri =  32767; if (ri < -32768) ri = -32768;
                tmp[f * 2]     = (int16_t)li;
                tmp[f * 2 + 1] = (int16_t)ri;
            }
        } else {
            num_frames = 0;
        }
        if (abl) free(abl);
        if (bbRetained) CFRelease(bbRetained);
    } else {
        memset(tmp, 0, num_frames * 2 * sizeof(int16_t));
    }

    if (num_frames > 0) ring_write(tmp, num_frames * 2);
    free(tmp);
}

- (void)stream:(SCStream *)stream didStopWithError:(NSError *)error {
    if (error) {
        mac_set_error("SCStream stopped: %s",
                [[error localizedDescription] UTF8String]);
    }
}

@end

/* ─────────────────────────────────────────────────────────────────────────────
 * Funzioni pubbliche chiamate da audio_engine.c
 * ───────────────────────────────────────────────────────────────────────────*/

void mac_engine_stop(void);

jboolean mac_engine_start(int sample_rate, int channels, int buffer_frames) {
    if (@available(macOS 12.3, *)) {
        if (g_mac_initialized) mac_engine_stop();

        g_mac_channels    = channels;
        g_mac_sample_rate = sample_rate;
        g_mac_error[0]    = '\0';

        g_ring = (RingBuffer *)calloc(1, sizeof(RingBuffer));
        if (!g_ring) {
            mac_set_error("Allocazione ring buffer fallita");
            return JNI_FALSE;
        }
        g_ring_draining = 0;

        g_sema = dispatch_semaphore_create(0);
        __block int start_ok = 0;

        [SCShareableContent getShareableContentWithCompletionHandler:
                ^(SCShareableContent *content, NSError *error) {
                    if (error || !content) {
                        mac_set_error("getShareableContent error: %s",
                                error ? [[error localizedDescription] UTF8String]
                                        : "content is nil");
                        dispatch_semaphore_signal(g_sema);
                        return;
                    }

                    /*
                     * Filtro: cattura tutto il display (audio incluso),
                     * escludendo la nostra stessa finestra per evitare feedback.
                     * Per loopback puro (solo audio) possiamo escludere tutte le
                     * finestre e tenere solo il display — SCKit catturerà comunque
                     * l'audio di sistema.
                     */
                    SCContentFilter *filter;
                    SCDisplay *display = content.displays.firstObject;
                    if (!display) {
                        mac_set_error("No display found");
                        dispatch_semaphore_signal(g_sema);
                        return;
                    }

                    filter = [[SCContentFilter alloc]
                            initWithDisplay:display
                           excludingWindows:@[]];

                    SCStreamConfiguration *cfg = [[SCStreamConfiguration alloc] init];
                    cfg.capturesAudio           = YES;
                    cfg.excludesCurrentProcessAudio = YES;  /* niente feedback */
                    cfg.sampleRate              = sample_rate;
                    cfg.channelCount            = channels;

                    /* Impostiamo dimensione frame in base al buffer_frames richiesto */
                    if (buffer_frames > 0) {
                        /*
                         * minimumFrameInterval determina con quale frequenza arrivano
                         * le callback. CMTime con valore 1/sample_rate * buffer_frames.
                         */
                        cfg.minimumFrameInterval = CMTimeMake(buffer_frames, sample_rate);
                    }

                    /* Non ci interessa il video: impostiamo risoluzione minima */
                    cfg.width  = 2;
                    cfg.height = 2;

                    WFASStreamDelegate *del = [[WFASStreamDelegate alloc] init];
                    del.targetChannels   = channels;
                    del.targetSampleRate = sample_rate;
                    g_delegate = del;

                    SCStream *stream = [[SCStream alloc]
                            initWithFilter:filter
                             configuration:cfg
                                  delegate:del];
                    g_stream = stream;

                    NSError *addErr = nil;
                    BOOL added = [stream addStreamOutput:del
                                                    type:SCStreamOutputTypeAudio
                                      sampleHandlerQueue:dispatch_get_global_queue(
                                              QOS_CLASS_USER_INTERACTIVE, 0)
                                                   error:&addErr];
                    if (!added) {
                        mac_set_error("addStreamOutput error: %s",
                                [[addErr localizedDescription] UTF8String]);
                        dispatch_semaphore_signal(g_sema);
                        return;
                    }

                    [stream startCaptureWithCompletionHandler:^(NSError *startErr) {
                        if (startErr) {
                            mac_set_error("startCapture error: %s",
                                    [[startErr localizedDescription] UTF8String]);
                            start_ok = 0;
                        } else {
                            printf("[AudioEngine/macOS] SCStream started. %d ch, %d Hz\n",
                                    channels, sample_rate);
                            start_ok = 1;
                        }
                        dispatch_semaphore_signal(g_sema);
                    }];
                }
        ];

        /* Attendi al massimo 5 secondi */
        dispatch_time_t timeout = dispatch_time(DISPATCH_TIME_NOW,
                (int64_t)(5 * NSEC_PER_SEC));
        long rc = dispatch_semaphore_wait(g_sema, timeout);
        if (rc != 0) {
            mac_set_error("Timeout in attesa di SCShareableContent");
            return JNI_FALSE;
        }

        if (!start_ok) return JNI_FALSE;

        g_mac_initialized = 1;
        return JNI_TRUE;

    } else {
        mac_set_error("ScreenCaptureKit richiede macOS 12.3 o superiore. "
                      "Installa BlackHole 2ch e riavvia l'app.");
        return JNI_FALSE;
    }
}

jint mac_engine_read(int16_t *out_buf, int num_stereo_samples) {
    if (!g_mac_initialized || !g_ring) return 0;

    for (int attempt = 0; attempt < 50; attempt++) {
        if (ring_read(out_buf, (size_t)(num_stereo_samples * 2))) {
            return (jint)num_stereo_samples;
        }
        struct timespec ts = {0, 1000000L};
        nanosleep(&ts, NULL);
    }

    return 0;
}

void mac_engine_stop(void) {
    if (!g_mac_initialized) return;
    g_mac_initialized = 0;

    if (g_stream) {
        if (@available(macOS 12.3, *)) {
            [(SCStream *)g_stream stopCaptureWithCompletionHandler:^(NSError *e) {
                if (e) fprintf(stderr, "[AudioEngine/macOS] stopCapture: %s\n",
                            [[e localizedDescription] UTF8String]);
            }];
        }
        g_stream = nil;
    }
    g_delegate = nil;

    if (g_ring) {
        free(g_ring);
        g_ring = NULL;
    }

    if (g_sema) {
        g_sema = NULL;
    }

    printf("[AudioEngine/macOS] Stopped.\n");
}

void mac_engine_get_error(char *buf, int buf_size) {
    strncpy(buf, g_mac_error, (size_t)buf_size - 1);
    buf[buf_size - 1] = '\0';
}

float mac_get_system_volume(void) {
    AudioObjectPropertyAddress addr = {
            kAudioHardwareServiceDeviceProperty_VirtualMainVolume,
            kAudioDevicePropertyScopeOutput,
            kAudioObjectPropertyElementMain
    };

    AudioDeviceID deviceID = kAudioObjectUnknown;
    UInt32 dataSize = sizeof(AudioDeviceID);
    AudioObjectPropertyAddress defaultAddr = {
            kAudioHardwarePropertyDefaultOutputDevice,
            kAudioObjectPropertyScopeGlobal,
            kAudioObjectPropertyElementMain
    };
    OSStatus st = AudioObjectGetPropertyData(kAudioObjectSystemObject, &defaultAddr,
            0, NULL, &dataSize, &deviceID);
    if (st != noErr || deviceID == kAudioObjectUnknown) return -1.0f;

    Float32 volume = 0.0f;
    dataSize = sizeof(Float32);
    st = AudioObjectGetPropertyData(deviceID, &addr, 0, NULL, &dataSize, &volume);
    if (st != noErr) return -1.0f;
    return (float)volume;
}

void mac_set_system_volume(float volume) {
    AudioDeviceID deviceID = kAudioObjectUnknown;
    UInt32 dataSize = sizeof(AudioDeviceID);
    AudioObjectPropertyAddress defaultAddr = {
            kAudioHardwarePropertyDefaultOutputDevice,
            kAudioObjectPropertyScopeGlobal,
            kAudioObjectPropertyElementMain
    };
    OSStatus st = AudioObjectGetPropertyData(kAudioObjectSystemObject, &defaultAddr,
            0, NULL, &dataSize, &deviceID);
    if (st != noErr || deviceID == kAudioObjectUnknown) return;

    AudioObjectPropertyAddress addr = {
            kAudioHardwareServiceDeviceProperty_VirtualMainVolume,
            kAudioDevicePropertyScopeOutput,
            kAudioObjectPropertyElementMain
    };
    Float32 v = (Float32)volume;
    dataSize = sizeof(Float32);
    AudioObjectSetPropertyData(deviceID, &addr, 0, NULL, dataSize, &v);
}