#include <android/log.h>
#include <jni.h>

namespace {
constexpr const char * kTag = "SsdRuntime";
constexpr const char * kVersion = "ssd-runtime 0.1";
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_org_supersimpledaydream_app_runtime_NativeRuntime_nativeVersion(JNIEnv * env, jclass) {
    __android_log_print(ANDROID_LOG_INFO, kTag, "native runtime bridge loaded");
    return env->NewStringUTF(kVersion);
}
