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
#import <CoreGraphics/CoreGraphics.h>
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
static _Atomic int g_mac_initialized = 0;
static int        g_mac_channels    = 2;

/* SCStream e delegate sono oggetti ObjC — li teniamo come puntatori void
 * per evitare di includere ScreenCaptureKit.h nel file C principale. */
static __strong id g_stream   = nil;
static __strong id g_delegate = nil;

/* One capture, from its start to its stop. What ScreenCaptureKit reports about
 * an earlier one is ignored: its callbacks can come late, on their own queues.
 * The lock covers this number, g_stream and g_delegate. ScreenCaptureKit is
 * never called with it held: it could be calling back at that moment. */
static pthread_mutex_t g_mac_lock = PTHREAD_MUTEX_INITIALIZER;
static _Atomic int    g_mac_session = 0;

/* The system ended the capture in use (see didStopWithError). */
static _Atomic int g_mac_dead = 0;

/* Why, for nativeCaptureState: the same values as in AudioEngine.kt. */
#define MAC_STATE_NORMAL          0
#define MAC_STATE_STOPPED_BY_USER 1
#define MAC_STATE_NO_DISPLAY      2
#define MAC_STATE_DISPLAY_OFF     3
static _Atomic int g_mac_state = MAC_STATE_NORMAL;

/* SCStreamErrorCode, by number: not every SDK has all the names. */
#define SC_ERR_USER_DECLINED     (-3801)
#define SC_ERR_NO_CAPTURE_SOURCE (-3815)
#define SC_ERR_USER_STOPPED      (-3817)

static void mac_set_error(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(g_mac_error, sizeof(g_mac_error), fmt, ap);
    va_end(ap);
    fprintf(stderr, "[AudioEngine/macOS] %s\n", g_mac_error);
}

static int mac_display_asleep(void) {
    return CGDisplayIsAsleep(CGMainDisplayID()) ? 1 : 0;
}

static int mac_screen_locked(void) {
    CFDictionaryRef d = CGSessionCopyCurrentDictionary();
    if (!d) return 0;
    CFTypeRef v = CFDictionaryGetValue(d, CFSTR("CGSSessionScreenIsLocked"));
    int locked = v && CFGetTypeID(v) == CFBooleanGetTypeID() && CFBooleanGetValue((CFBooleanRef)v);
    CFRelease(d);
    return locked;
}

/* Records an error and what it means for whoever would try again:
 *  - the user ended the capture from the menu bar of macOS, or took the
 *    permission away: it must not start again by itself;
 *  - there is no display to capture from, or it is asleep or locked.
 *    ScreenCaptureKit captures the audio along with a display and ends when
 *    that sleeps: the capture can only wait for it to come back. */
static void mac_failed(const char *what, NSError *error) {
    mac_set_error("%s: %s", what,
            error ? [[error localizedDescription] UTF8String] : "no reason given");
    NSInteger code = (error && [[error domain] isEqualToString:SCStreamErrorDomain]) ? [error code] : 0;
    if (code == SC_ERR_USER_STOPPED || code == SC_ERR_USER_DECLINED)
        g_mac_state = MAC_STATE_STOPPED_BY_USER;
    else if (mac_display_asleep() || mac_screen_locked())
        g_mac_state = MAC_STATE_DISPLAY_OFF;
    else
        g_mac_state = (code == SC_ERR_NO_CAPTURE_SOURCE) ? MAC_STATE_NO_DISPLAY : MAC_STATE_NORMAL;
}

/* ─────────────────────────────────────────────────────────────────────────────
 * Delegate di SCStream
 * ───────────────────────────────────────────────────────────────────────────*/

API_AVAILABLE(macos(12.3))
@interface WFASStreamDelegate : NSObject <SCStreamOutput, SCStreamDelegate>
@property (nonatomic, assign) int targetChannels;
@property (nonatomic, assign) int targetSampleRate;
@property (nonatomic, assign) int session;
@end

@implementation WFASStreamDelegate

- (void)stream:(SCStream *)stream
didOutputSampleBuffer:(CMSampleBufferRef)sampleBuffer
        ofType:(SCStreamOutputType)type {

    if (type != SCStreamOutputTypeAudio) return;
    if (self.session != g_mac_session) return;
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

    if ((int)src_sr != self.targetSampleRate && (int)src_sr != 0) {
        static int s_warned_sr = 0;
        if (!s_warned_sr) {
            fprintf(stderr,
                    "[AudioEngine/macOS] WARNING: source sample rate %.0f != requested %d. "
                    "Audio will sound wrong (chipmunk/slow).\n",
                    src_sr, self.targetSampleRate);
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

/* The system stopped the capture. Without this the reads found nothing for
 * ever, and the server went on sending silence. */
- (void)stream:(SCStream *)stream didStopWithError:(NSError *)error {
    pthread_mutex_lock(&g_mac_lock);
    /* Only the first reason counts. */
    if (self.session == g_mac_session && !g_mac_dead) {
        mac_failed("Capture stopped", error);
        g_mac_dead = 1;
    }
    pthread_mutex_unlock(&g_mac_lock);
}

@end

/* ─────────────────────────────────────────────────────────────────────────────
 * Funzioni pubbliche chiamate da audio_engine.c
 * ───────────────────────────────────────────────────────────────────────────*/

void mac_engine_stop(void);

/* Ends the session in use and hands over its stream, to be stopped. */
API_AVAILABLE(macos(12.3))
static SCStream *mac_end_session(void) {
    pthread_mutex_lock(&g_mac_lock);
    g_mac_session++;
    SCStream *stream = (SCStream *)g_stream;
    g_stream   = nil;
    g_delegate = nil;
    pthread_mutex_unlock(&g_mac_lock);
    return stream;
}

API_AVAILABLE(macos(12.3))
static void mac_stop_stream(SCStream *stream) {
    [stream stopCaptureWithCompletionHandler:^(NSError *e) {
        if (e) fprintf(stderr, "[AudioEngine/macOS] stopCapture: %s\n",
                    [[e localizedDescription] UTF8String]);
    }];
}

jboolean mac_engine_start(int sample_rate, int channels, int buffer_frames) {
    if (@available(macOS 12.3, *)) {
        if (g_mac_initialized) mac_engine_stop();

        /* Waiting for the display: no need to ask while it is still off. */
        if (g_mac_state == MAC_STATE_DISPLAY_OFF && mac_display_asleep()) return JNI_FALSE;

        g_mac_channels = channels;
        g_mac_error[0]    = '\0';

        /* Allocated once and kept: a last callback of the capture before can
         * still be writing to it. */
        if (!g_ring) g_ring = (RingBuffer *)calloc(1, sizeof(RingBuffer));
        if (!g_ring) {
            mac_set_error("Out of memory for the ring buffer");
            return JNI_FALSE;
        }
        ring_reset();

        pthread_mutex_lock(&g_mac_lock);
        const int session = ++g_mac_session;
        g_mac_dead  = 0;
        g_mac_state = MAC_STATE_NORMAL;
        pthread_mutex_unlock(&g_mac_lock);

        /* Of this start only: an answer that comes after the timeout must not
         * wake the next one. */
        dispatch_semaphore_t sema = dispatch_semaphore_create(0);
        __block int start_ok = 0;

        [SCShareableContent getShareableContentWithCompletionHandler:
                ^(SCShareableContent *content, NSError *error) {
                    SCDisplay *display = content.displays.firstObject;
                    if (error || !display) {
                        pthread_mutex_lock(&g_mac_lock);
                        if (session == g_mac_session) {
                            if (error || !content) {
                                mac_failed("getShareableContent error", error);
                            } else {
                                mac_set_error("No display found");
                                g_mac_state = (mac_display_asleep() || mac_screen_locked())
                                        ? MAC_STATE_DISPLAY_OFF : MAC_STATE_NO_DISPLAY;
                            }
                        }
                        pthread_mutex_unlock(&g_mac_lock);
                        dispatch_semaphore_signal(sema);
                        return;
                    }

                    /*
                     * Filtro: cattura tutto il display (audio incluso),
                     * escludendo la nostra stessa finestra per evitare feedback.
                     * Per loopback puro (solo audio) possiamo escludere tutte le
                     * finestre e tenere solo il display — SCKit catturerà comunque
                     * l'audio di sistema.
                     */
                    SCContentFilter *filter = [[SCContentFilter alloc]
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
                    del.session          = session;

                    SCStream *stream = [[SCStream alloc]
                            initWithFilter:filter
                             configuration:cfg
                                  delegate:del];

                    NSError *addErr = nil;
                    BOOL added = [stream addStreamOutput:del
                                                    type:SCStreamOutputTypeAudio
                                      sampleHandlerQueue:dispatch_get_global_queue(
                                              QOS_CLASS_USER_INTERACTIVE, 0)
                                                   error:&addErr];

                    pthread_mutex_lock(&g_mac_lock);
                    int current = session == g_mac_session;     /* or too late */
                    if (current && added) {
                        g_stream   = stream;
                        g_delegate = del;
                    } else if (current) {
                        mac_failed("addStreamOutput error", addErr);
                    }
                    pthread_mutex_unlock(&g_mac_lock);
                    if (!current || !added) {
                        dispatch_semaphore_signal(sema);
                        return;
                    }

                    [stream startCaptureWithCompletionHandler:^(NSError *startErr) {
                        pthread_mutex_lock(&g_mac_lock);
                        int late = session != g_mac_session;
                        if (!late && startErr) mac_failed("startCapture error", startErr);
                        if (!late && !startErr) {
                            printf("[AudioEngine/macOS] SCStream started. %d ch, %d Hz\n",
                                    channels, sample_rate);
                            start_ok = 1;
                        }
                        pthread_mutex_unlock(&g_mac_lock);
                        /* Nobody waits for this capture any more: it must not
                         * go on by itself. */
                        if (late && !startErr) mac_stop_stream(stream);
                        dispatch_semaphore_signal(sema);
                    }];
                }
        ];

        /* Attendi al massimo 5 secondi */
        dispatch_time_t timeout = dispatch_time(DISPATCH_TIME_NOW,
                (int64_t)(5 * NSEC_PER_SEC));
        if (dispatch_semaphore_wait(sema, timeout) != 0)
            mac_set_error("ScreenCaptureKit did not answer in time");

        pthread_mutex_lock(&g_mac_lock);
        int ok = start_ok;
        pthread_mutex_unlock(&g_mac_lock);
        if (!ok) {
            mac_end_session();
            return JNI_FALSE;
        }

        g_mac_initialized = 1;
        return JNI_TRUE;

    } else {
        mac_set_error("ScreenCaptureKit richiede macOS 12.3 o superiore. "
                      "Installa BlackHole 2ch e riavvia l'app.");
        return JNI_FALSE;
    }
}

/* Frames read, 0 when there is nothing yet, -1 when the system ended the capture. */
jint mac_engine_read(int16_t *out_buf, int num_stereo_samples) {
    if (!g_mac_initialized || !g_ring) return 0;

    for (int attempt = 0; attempt < 50; attempt++) {
        if (g_mac_dead) return -1;
        if (ring_read(out_buf, (size_t)(num_stereo_samples * 2))) {
            return (jint)num_stereo_samples;
        }
        struct timespec ts = {0, 1000000L};
        nanosleep(&ts, NULL);
    }

    return 0;
}

int mac_engine_state(void) { return g_mac_state; }

void mac_engine_stop(void) {
    if (!g_mac_initialized) return;
    g_mac_initialized = 0;

    if (@available(macOS 12.3, *)) {
        int dead = g_mac_dead;
        SCStream *stream = mac_end_session();
        /* One that the system already stopped only needs to be released. */
        if (stream && !dead) mac_stop_stream(stream);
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