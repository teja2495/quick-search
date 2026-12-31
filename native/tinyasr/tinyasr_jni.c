// JNI bridge between com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrNative and TinyASR's C API.
// Built by build.sh. Every call for a model and its sessions must come from the same thread.
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "tinyasr.h"
#include "tinylid.h"

#define JNI_FN(name) Java_com_tk_quicksearch_search_voiceSearch_tinyAsr_TinyAsrNative_##name

// Keeps the calling thread, and the worker threads TinyASR starts from it, on the fastest cores.
// Returns how many there are, or 0 when unknown (nothing is pinned then).
static int pin_to_big_cores(void) {
    int capacity[CPU_SETSIZE], count = 0, max = 0, big = 0;
    for (; count < CPU_SETSIZE; count++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", count);
        FILE *file = fopen(path, "r");
        if (file == NULL) break;
        if (fscanf(file, "%d", &capacity[count]) != 1) capacity[count] = 0;
        fclose(file);
        if (capacity[count] > max) max = capacity[count];
    }
    if (max == 0) return 0;
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < count; i++) {
        if (capacity[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    return sched_setaffinity(0, sizeof set, &set) == 0 ? big : 0;
}

// JSON as raw UTF-8 bytes: NewStringUTF expects modified UTF-8 and rejects 4-byte characters.
static jbyteArray to_bytes(JNIEnv *env, const char *text) {
    if (text == NULL) return NULL;
    jsize length = (jsize)strlen(text);
    jbyteArray result = (*env)->NewByteArray(env, length);
    if (result != NULL) (*env)->SetByteArrayRegion(env, result, 0, length, (const jbyte *)text);
    return result;
}

static void throw_error(JNIEnv *env, const char *message) {
    jclass type = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (type != NULL) (*env)->ThrowNew(env, type, message);
}

JNIEXPORT jlong JNICALL JNI_FN(loadModel)(JNIEnv *env, jobject self, jstring model_path, jstring vad_path) {
    const char *model = (*env)->GetStringUTFChars(env, model_path, NULL);
    if (model == NULL) return 0;
    const char *vad = (*env)->GetStringUTFChars(env, vad_path, NULL);
    if (vad == NULL) {
        (*env)->ReleaseStringUTFChars(env, model_path, model);
        return 0;
    }
    char error[256] = "";
    tinyasr_models *models = tinyasr_load_file(model, vad, error, sizeof error);
    (*env)->ReleaseStringUTFChars(env, model_path, model);
    (*env)->ReleaseStringUTFChars(env, vad_path, vad);
    if (models == NULL) {
        throw_error(env, error);
        return 0;
    }
    int big = pin_to_big_cores();
    tinyasr_set_threads(models, big > 0 ? (uint32_t)big : 1);
    return (jlong)(intptr_t)models;
}

JNIEXPORT void JNICALL JNI_FN(freeModel)(JNIEnv *env, jobject self, jlong models) {
    tinyasr_free((tinyasr_models *)(intptr_t)models);
}

// The codes of the languages in the model, separated by newlines.
JNIEXPORT jstring JNICALL JNI_FN(languages)(JNIEnv *env, jobject self, jlong models) {
    const tinyasr_models *loaded = (const tinyasr_models *)(intptr_t)models;
    char codes[512] = "";
    uint32_t count = tinyasr_lang_count(loaded);
    for (uint32_t i = 0; i < count; i++) {
        const char *code = tinyasr_lang(loaded, i);
        size_t used = strlen(codes);
        if (code == NULL || used + strlen(code) + 2 > sizeof codes) break;
        snprintf(codes + used, sizeof codes - used, "%s\n", code);
    }
    return (*env)->NewStringUTF(env, codes);
}

JNIEXPORT jlong JNICALL JNI_FN(newSession)(JNIEnv *env, jobject self, jlong models, jstring language) {
    const char *code = (*env)->GetStringUTFChars(env, language, NULL);
    if (code == NULL) return 0;
    char error[256] = "";
    tinyasr_session *session =
        tinyasr_session_new((const tinyasr_models *)(intptr_t)models, code, NULL, 0, 0, error, sizeof error);
    (*env)->ReleaseStringUTFChars(env, language, code);
    if (session == NULL) throw_error(env, error);
    return (jlong)(intptr_t)session;
}

JNIEXPORT jbyteArray JNICALL JNI_FN(push)(JNIEnv *env, jobject self, jlong session, jfloatArray samples, jint count) {
    if (count < 0 || count > (*env)->GetArrayLength(env, samples)) {
        throw_error(env, "Bad sample count");
        return NULL;
    }
    jfloat *audio = (*env)->GetFloatArrayElements(env, samples, NULL);
    if (audio == NULL) return NULL;
    const char *events = tinyasr_session_push((tinyasr_session *)(intptr_t)session, audio, (size_t)count);
    (*env)->ReleaseFloatArrayElements(env, samples, audio, JNI_ABORT);
    return to_bytes(env, events);
}

JNIEXPORT jbyteArray JNICALL JNI_FN(finish)(JNIEnv *env, jobject self, jlong session) {
    return to_bytes(env, tinyasr_session_finish((tinyasr_session *)(intptr_t)session));
}

JNIEXPORT void JNICALL JNI_FN(freeSession)(JNIEnv *env, jobject self, jlong session) {
    tinyasr_session_free((tinyasr_session *)(intptr_t)session);
}

// Loads the language detector from the bytes of its file and of the Silero VAD. Returns 0 when they can't be read.
JNIEXPORT jlong JNICALL JNI_FN(loadDetector)(JNIEnv *env, jobject self, jbyteArray model, jbyteArray vad) {
    jbyte *bytes = (*env)->GetByteArrayElements(env, model, NULL);
    if (bytes == NULL) return 0;
    TinylidModel *detector = tinylid_load((const uint8_t *)bytes, (size_t)(*env)->GetArrayLength(env, model));
    (*env)->ReleaseByteArrayElements(env, model, bytes, JNI_ABORT);
    if (detector == NULL) return 0;
    bytes = (*env)->GetByteArrayElements(env, vad, NULL);
    int32_t result = -1;
    if (bytes != NULL) {
        result = tinylid_set_vad(detector, (const uint8_t *)bytes, (size_t)(*env)->GetArrayLength(env, vad));
        (*env)->ReleaseByteArrayElements(env, vad, bytes, JNI_ABORT);
    }
    if (result != 0) {
        tinylid_free(detector);
        return 0;
    }
    return (jlong)(intptr_t)detector;
}

JNIEXPORT void JNICALL JNI_FN(freeDetector)(JNIEnv *env, jobject self, jlong detector) {
    tinylid_free((TinylidModel *)(intptr_t)detector);
}

// How many of the 16 kHz samples are speech, or -1 on an error.
JNIEXPORT jint JNICALL JNI_FN(speechSamples)(JNIEnv *env, jobject self, jlong detector, jfloatArray samples, jint count) {
    if (count <= 0 || count > (*env)->GetArrayLength(env, samples)) return count == 0 ? 0 : -1;
    float *speech = malloc((size_t)count * sizeof *speech);
    if (speech == NULL) return -1;
    jfloat *audio = (*env)->GetFloatArrayElements(env, samples, NULL);
    int64_t length = -1;
    if (audio != NULL) {
        length = tinylid_speech((const TinylidModel *)(intptr_t)detector, audio, (size_t)count, speech);
        (*env)->ReleaseFloatArrayElements(env, samples, audio, JNI_ABORT);
    }
    free(speech);
    return (jint)length;
}

// The likeliest of the comma-separated candidates, or null when there is no speech. Its probability goes to
// the first element of confidence.
JNIEXPORT jstring JNICALL JNI_FN(detectLanguage)(JNIEnv *env, jobject self, jlong detector, jfloatArray samples,
                                                 jint count, jstring candidates, jfloatArray confidence) {
    if (count <= 0 || count > (*env)->GetArrayLength(env, samples)) return NULL;
    const char *codes = (*env)->GetStringUTFChars(env, candidates, NULL);
    if (codes == NULL) return NULL;
    char language[32] = "";
    float probability = 0;
    int32_t result = -1;
    jfloat *audio = (*env)->GetFloatArrayElements(env, samples, NULL);
    if (audio != NULL) {
        result = tinylid_detect((const TinylidModel *)(intptr_t)detector, audio, (size_t)count, codes, language,
                                sizeof language, &probability);
        (*env)->ReleaseFloatArrayElements(env, samples, audio, JNI_ABORT);
    }
    (*env)->ReleaseStringUTFChars(env, candidates, codes);
    if (result != 1) return NULL;
    (*env)->SetFloatArrayRegion(env, confidence, 0, 1, &probability);
    return (*env)->NewStringUTF(env, language);
}
