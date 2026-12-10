#include <android/log.h>
#include <jni.h>

#include <cstdio>
#include <mutex>
#include <string>

namespace {
constexpr const char * kTag = "SsdRuntime";
constexpr const char * kVersion = "ssd-runtime 0.1";

struct RuntimeSettings {
    float horizontal_usage = 1.0f;
    float vertical_usage = 1.0f;
    float ipd_meters = 0.064f;
    float requested_refresh_rate_hz = 0.0f;
    int lock_state = 0;
    bool foveation_enabled = true;
};

std::mutex g_settings_mutex;
RuntimeSettings g_settings;

std::string settings_summary() {
    std::lock_guard lock(g_settings_mutex);
    char buffer[192];
    std::snprintf(
        buffer,
        sizeof(buffer),
        "h=%.0f%% v=%.0f%% ipd=%.1fmm rate=%.0fHz lock=%d fov=%d",
        g_settings.horizontal_usage * 100.0f,
        g_settings.vertical_usage * 100.0f,
        g_settings.ipd_meters * 1000.0f,
        g_settings.requested_refresh_rate_hz,
        g_settings.lock_state,
        g_settings.foveation_enabled ? 1 : 0);
    return buffer;
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_org_supersimpledaydream_app_runtime_NativeRuntime_nativeVersion(JNIEnv * env, jobject) {
    __android_log_print(ANDROID_LOG_INFO, kTag, "native runtime bridge loaded");
    return env->NewStringUTF(kVersion);
}

extern "C" JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_runtime_NativeRuntime_nativeApplyDisplaySettings(
    JNIEnv *,
    jobject,
    jfloat horizontal_usage,
    jfloat vertical_usage,
    jfloat ipd_meters,
    jboolean foveation_enabled) {
    std::lock_guard lock(g_settings_mutex);
    g_settings.horizontal_usage = horizontal_usage;
    g_settings.vertical_usage = vertical_usage;
    g_settings.ipd_meters = ipd_meters;
    g_settings.foveation_enabled = foveation_enabled;
}

extern "C" JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_runtime_NativeRuntime_nativeSetRequestedRefreshRate(
    JNIEnv *,
    jobject,
    jfloat rate_hz) {
    std::lock_guard lock(g_settings_mutex);
    g_settings.requested_refresh_rate_hz = rate_hz;
}

extern "C" JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_runtime_NativeRuntime_nativeSetLockState(
    JNIEnv *,
    jobject,
    jint lock_state) {
    std::lock_guard lock(g_settings_mutex);
    g_settings.lock_state = lock_state;
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_supersimpledaydream_app_runtime_NativeRuntime_nativeSettingsSummary(JNIEnv * env, jobject) {
    return env->NewStringUTF(settings_summary().c_str());
}
