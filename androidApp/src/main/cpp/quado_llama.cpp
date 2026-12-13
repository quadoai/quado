// Quado's model on the phone: the GGUF through llama.cpp (docs/quado-model-training.md, Stage F).
// Three calls: load a model, generate from one prompt (streaming pieces to Kotlin, which may stop it), free.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include "llama.h"

#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "QuadoLlama", __VA_ARGS__)

namespace {
struct Engine { llama_model *model; llama_context *ctx; };
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_quadrant_app_assist_LlamaNative_load(JNIEnv *env, jobject, jstring jpath, jint nCtx, jint threads) {
    static bool started = false;
    if (!started) { llama_backend_init(); started = true; }
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    llama_model *model = llama_model_load_from_file(path, llama_model_default_params());
    env->ReleaseStringUTFChars(jpath, path);
    if (!model) { LOGW("model failed to load"); return 0; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) nCtx;
    cp.n_batch = (uint32_t) nCtx;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    llama_context *ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); LOGW("context failed"); return 0; }
    return (jlong) new Engine{model, ctx};
}

// Returns the number of pieces produced, or a negative code. sink.piece(bytes) returns false to stop.
// shortcut: llama_batch_get_one/llama_decode are deprecated at this llama.cpp commit; move to llama_batch_ext when they go.
extern "C" JNIEXPORT jint JNICALL
Java_com_quadrant_app_assist_LlamaNative_generate(JNIEnv *env, jobject, jlong handle, jstring jprompt, jint maxTokens,
                                                  jfloat temp, jint topK, jfloat topP, jint seed, jobject sink) {
    auto *e = (Engine *) handle;
    if (!e) return -1;
    const llama_vocab *vocab = llama_model_get_vocab(e->model);
    const char *p = env->GetStringUTFChars(jprompt, nullptr);
    std::string prompt(p);
    env->ReleaseStringUTFChars(jprompt, p);

    // The prompt carries the chat markers itself; parse them as special tokens and add <bos>.
    int n = -llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, true);
    if (n <= 0) return -2;
    std::vector<llama_token> tokens(n);
    if (llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), n, true, true) < 0) return -2;
    int room = (int) llama_n_ctx(e->ctx) - n;
    if (room <= 0) return -3;
    if (maxTokens > room) maxTokens = room;

    llama_memory_clear(llama_get_memory(e->ctx), true);
    if (llama_decode(e->ctx, llama_batch_get_one(tokens.data(), n)) != 0) return -4;

    llama_sampler *s = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(s, llama_sampler_init_top_k(topK));
    llama_sampler_chain_add(s, llama_sampler_init_top_p(topP, 1));
    llama_sampler_chain_add(s, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(s, llama_sampler_init_dist((uint32_t) seed));

    jmethodID piece = env->GetMethodID(env->GetObjectClass(sink), "piece", "([B)Z");
    int produced = 0;
    char buf[256];
    while (produced < maxTokens) {
        llama_token t = llama_sampler_sample(s, e->ctx, -1);
        if (llama_vocab_is_eog(vocab, t)) break;
        int len = llama_token_to_piece(vocab, t, buf, sizeof buf, 0, false);
        produced++;
        if (len > 0) {
            jbyteArray bytes = env->NewByteArray(len);
            env->SetByteArrayRegion(bytes, 0, len, (const jbyte *) buf);
            jboolean more = env->CallBooleanMethod(sink, piece, bytes);
            env->DeleteLocalRef(bytes);
            if (!more || env->ExceptionCheck()) break;
        }
        if (llama_decode(e->ctx, llama_batch_get_one(&t, 1)) != 0) break;
    }
    llama_sampler_free(s);
    return produced;
}

extern "C" JNIEXPORT void JNICALL
Java_com_quadrant_app_assist_LlamaNative_free(JNIEnv *, jobject, jlong handle) {
    auto *e = (Engine *) handle;
    if (!e) return;
    llama_free(e->ctx);
    llama_model_free(e->model);
    delete e;
}
