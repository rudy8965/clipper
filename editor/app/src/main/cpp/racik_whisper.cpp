// Jembatan JNI ke whisper.cpp untuk subtitle otomatis Racik.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <thread>
#include <algorithm>
#include "whisper.h"

#define TAG "RacikWhisper"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

namespace {
struct Panggil {
    JNIEnv *env;
    jobject obj;
    jmethodID metode;
};

void progres(struct whisper_context *, struct whisper_state *, int persen, void *data) {
    auto *p = static_cast<Panggil *>(data);
    if (p && p->obj && p->metode) p->env->CallVoidMethod(p->obj, p->metode, (jint) persen);
}

bool batal(void *data) {
    auto *flag = static_cast<volatile bool *>(data);
    return flag && *flag;
}

volatile bool g_batal = false;
}

extern "C" JNIEXPORT jlong JNICALL
Java_id_racik_editor_media_Whisper_muat(JNIEnv *env, jclass, jstring jalur) {
    const char *p = env->GetStringUTFChars(jalur, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    whisper_context *ctx = whisper_init_from_file_with_params(p, cp);
    env->ReleaseStringUTFChars(jalur, p);
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_id_racik_editor_media_Whisper_lepas(JNIEnv *, jclass, jlong c) {
    if (c) whisper_free(reinterpret_cast<whisper_context *>(c));
}

extern "C" JNIEXPORT void JNICALL
Java_id_racik_editor_media_Whisper_batalkan(JNIEnv *, jclass) {
    g_batal = true;
}

extern "C" JNIEXPORT jstring JNICALL
Java_id_racik_editor_media_Whisper_info(JNIEnv *env, jclass) {
    return env->NewStringUTF(whisper_print_system_info());
}

// Hasil: baris "t0_ms\tt1_ms\tteks\n" per segmen, sebagai byte UTF-8 (teks whisper bisa berisi byte
// yang tidak sah untuk NewStringUTF).
extern "C" JNIEXPORT jbyteArray JNICALL
Java_id_racik_editor_media_Whisper_transkrip(JNIEnv *env, jclass, jlong c, jfloatArray pcm, jstring jbahasa,
                                              jint maksHuruf, jobject pendengar) {
    auto *ctx = reinterpret_cast<whisper_context *>(c);
    if (!ctx) return env->NewByteArray(0);
    g_batal = false;
    jsize n = env->GetArrayLength(pcm);
    jfloat *data = env->GetFloatArrayElements(pcm, nullptr);
    const char *bahasa = env->GetStringUTFChars(jbahasa, nullptr);

    whisper_full_params wp = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    unsigned int inti = std::thread::hardware_concurrency();
    wp.n_threads = (int) std::max(1u, std::min(4u, inti == 0 ? 2u : inti));
    wp.print_realtime = false;
    wp.print_progress = false;
    wp.print_timestamps = false;
    wp.print_special = false;
    wp.translate = false;
    wp.no_context = true;
    wp.single_segment = false;
    wp.suppress_blank = true;
    std::string lang(bahasa);
    wp.language = lang == "auto" ? nullptr : lang.c_str();
    wp.detect_language = false;
    if (maksHuruf > 0) {
        wp.token_timestamps = true;
        wp.max_len = maksHuruf;
        wp.split_on_word = true;
    }
    Panggil p{env, pendengar, nullptr};
    if (pendengar) {
        jclass k = env->GetObjectClass(pendengar);
        p.metode = env->GetMethodID(k, "kemajuan", "(I)V");
        wp.progress_callback = progres;
        wp.progress_callback_user_data = &p;
    }
    wp.abort_callback = batal;
    wp.abort_callback_user_data = (void *) &g_batal;

    LOGI("transkrip %d sampel, bahasa %s, %d inti", (int) n, bahasa, wp.n_threads);
    int r = whisper_full(ctx, wp, data, n);
    env->ReleaseFloatArrayElements(pcm, data, JNI_ABORT);

    std::string hasil;
    if (r == 0) {
        int s = whisper_full_n_segments(ctx);
        for (int i = 0; i < s; i++) {
            const char *teks = whisper_full_get_segment_text(ctx, i);
            int64_t t0 = whisper_full_get_segment_t0(ctx, i) * 10;
            int64_t t1 = whisper_full_get_segment_t1(ctx, i) * 10;
            hasil += std::to_string(t0) + "\t" + std::to_string(t1) + "\t" + (teks ? teks : "") + "\n";
        }
    } else {
        LOGI("whisper_full gagal: %d", r);
    }
    env->ReleaseStringUTFChars(jbahasa, bahasa);
    jbyteArray keluar = env->NewByteArray((jsize) hasil.size());
    env->SetByteArrayRegion(keluar, 0, (jsize) hasil.size(), reinterpret_cast<const jbyte *>(hasil.data()));
    return keluar;
}
