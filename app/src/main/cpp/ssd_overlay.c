// Copyright 2026, Super Simple Daydream contributors.
// SPDX-License-Identifier: BSL-1.0
/*!
 * @file
 * @brief OpenXR overlay session: the dock rendered above running VR apps.
 *
 * The app already hosts the out-of-process Monado runtime server; this
 * library is a second OpenXR client in the same process. It speaks the
 * loader-runtime negotiation protocol directly against libopenxr_monado.so
 * (no Khronos loader needed), creates an XR_EXTX_overlay session and
 * submits one quad layer above the streaming app's layers.
 *
 * Content: the dock bitmap is rendered by the Kotlin side (Canvas) and
 * pushed over JNI; this side draws it into the swapchain, draws the
 * cursor, hit-tests the aim ray against the quad and reports clicks.
 */

#include <EGL/egl.h>
#include <GLES2/gl2.h>
#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>
#include <pthread.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "openxr/openxr.h"
#include "openxr/openxr_loader_negotiation.h"
#define XR_USE_PLATFORM_ANDROID
#define XR_USE_GRAPHICS_API_OPENGL_ES
#include "openxr/openxr_platform.h"

#define LOG_TAG "SsdOverlay"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define DOCK_WIDTH_PX 1024
#define DOCK_HEIGHT_PX 288
// GL_RGBA8 as a swapchain format id; GLES2 headers do not define it.
#define SSD_GL_RGBA8 0x8058
#define SSD_GL_SRGB8_ALPHA8 0x8C43
#define DOCK_WIDTH_M 0.9f
#define DOCK_HEIGHT_M (DOCK_WIDTH_M * DOCK_HEIGHT_PX / DOCK_WIDTH_PX)
#define DOCK_MAX_REGIONS 8
#define SWAPCHAIN_IMAGE_COUNT 4
#define OPENXR_RUNTIME_SO "libopenxr_monado.so"

/*!
 * Every OpenXR entry point we use, loaded through the negotiated
 * getInstanceProcAddr. Named fn_xr* to keep greppability.
 */
#define XR_FUNCTIONS(X)                                                                                            \
	X(xrInitializeLoaderKHR)                                                                                   \
	X(xrEnumerateInstanceExtensionProperties)                                                                  \
	X(xrCreateInstance)                                                                                        \
	X(xrDestroyInstance)                                                                                      \
	X(xrGetSystem)                                                                                            \
	X(xrGetOpenGLESGraphicsRequirementsKHR)                                                                           \
	X(xrStringToPath)                                                                                         \
	X(xrCreateSession)                                                                                         \
	X(xrDestroySession)                                                                                       \
	X(xrCreateReferenceSpace)                                                                                 \
	X(xrDestroySpace)                                                                                         \
	X(xrEnumerateSwapchainFormats)                                                                            \
	X(xrCreateSwapchain)                                                                                       \
	X(xrDestroySwapchain)                                                                                     \
	X(xrEnumerateSwapchainImages)                                                                             \
	X(xrAcquireSwapchainImage)                                                                                \
	X(xrWaitSwapchainImage)                                                                                   \
	X(xrReleaseSwapchainImage)                                                                                \
	X(xrCreateActionSet)                                                                                      \
	X(xrDestroyActionSet)                                                                                     \
	X(xrCreateAction)                                                                                         \
	X(xrDestroyAction)                                                                                        \
	X(xrSuggestInteractionProfileBindings)                                                                    \
	X(xrAttachSessionActionSets)                                                                              \
	X(xrCreateActionSpace)                                                                                    \
	X(xrLocateSpace)                                                                                          \
	X(xrSyncActions)                                                                                          \
	X(xrGetActionStateFloat)                                                                                  \
	X(xrPollEvent)                                                                                            \
	X(xrBeginSession)                                                                                         \
	X(xrEndSession)                                                                                           \
	X(xrRequestExitSession)                                                                                    \
	X(xrWaitFrame)                                                                                            \
	X(xrBeginFrame)                                                                                           \
	X(xrEndFrame)

#define X(name) static PFN_##name fn_##name;
XR_FUNCTIONS(X)
#undef X

/*!
 * Dock geometry in STAGE space. The head is 3DOF at the stage origin
 * (after recenter it faces -Z), so a fixed pose in front of the user
 * works for both the shell and streamed apps.
 */
static const XrPosef DOCK_POSE = {
    .orientation = {.x = 0.f, .y = 0.f, .z = 0.f, .w = 1.f},
    .position = {.x = 0.f, .y = 1.35f, .z = -1.1f},
};

struct overlay_state
{
	// JNI
	JavaVM *vm;
	jobject controller; ///< global ref to the OverlayController instance
	jobject context; ///< global ref to the app context

	// Runtime loading
	void *runtime_so;
	PFN_xrGetInstanceProcAddr gpa;

	// OpenXR
	XrInstance instance;
	XrSystemId system;
	XrSession session;
	bool session_begun;
	bool session_running;
	XrSpace stage;
	XrActionSet action_set;
	XrAction aim_action;
	XrAction trigger_action;
	XrSpace aim_space[2];
	bool space_valid[2];
	XrSwapchain swapchain;
	GLuint swapchain_fbos[SWAPCHAIN_IMAGE_COUNT];
	uint32_t swapchain_length;

	// EGL
	EGLDisplay display;
	EGLConfig config;
	EGLContext egl_context;
	EGLSurface surface;

	// GL resources
	GLuint dock_texture;
	GLuint cursor_texture;
	GLuint program;

	// Dock content (owned by the content mutex)
	pthread_mutex_t content_mutex;
	uint32_t *dock_pixels; ///< RGBA8, swapped in from Kotlin
	uint32_t dock_pixels_width;
	uint32_t dock_pixels_height;
	bool dock_dirty;
	float regions[DOCK_MAX_REGIONS][4]; ///< u0 v0 u1 v1, normalized, v from top
	int region_count;
	bool visible;

	// Click tracking (frame loop only)
	float last_trigger;

	// Loop control
	pthread_t thread;
	volatile bool running;
};

static struct overlay_state g_state = {0};

// ---------------------------------------------------------------------------
// GLES
// ---------------------------------------------------------------------------

static const char *kVertexShader =
    "attribute vec2 a_pos;\n"
    "varying vec2 v_uv;\n"
    "void main() {\n"
    "  v_uv = a_pos * 0.5 + 0.5;\n"
    "  gl_Position = vec4(a_pos, 0.0, 1.0);\n"
    "}\n";

static const char *kFragmentShader =
    "precision mediump float;\n"
    "uniform sampler2D u_tex;\n"
    "uniform vec4 u_color;\n"
    "varying vec2 v_uv;\n"
    "void main() {\n"
    "  gl_FragColor = texture2D(u_tex, v_uv) * u_color;\n"
    "}\n";

static GLuint
compile_shader(GLenum type, const char *source)
{
	GLuint shader = glCreateShader(type);
	glShaderSource(shader, 1, &source, NULL);
	glCompileShader(shader);
	GLint ok = GL_FALSE;
	glGetShaderiv(shader, GL_COMPILE_STATUS, &ok);
	if (!ok) {
		LOGE("shader compile failed");
		glDeleteShader(shader);
		return 0;
	}
	return shader;
}

static bool
init_gl(void)
{
	GLuint vertex = compile_shader(GL_VERTEX_SHADER, kVertexShader);
	GLuint fragment = compile_shader(GL_FRAGMENT_SHADER, kFragmentShader);
	if (vertex == 0 || fragment == 0) {
		return false;
	}
	g_state.program = glCreateProgram();
	glAttachShader(g_state.program, vertex);
	glAttachShader(g_state.program, fragment);
	glLinkProgram(g_state.program);
	glDeleteShader(vertex);
	glDeleteShader(fragment);
	GLint ok = GL_FALSE;
	glGetProgramiv(g_state.program, GL_LINK_STATUS, &ok);
	if (!ok) {
		LOGE("program link failed");
		return false;
	}

	glGenTextures(1, &g_state.dock_texture);
	glGenTextures(1, &g_state.cursor_texture);

	// A 32x32 soft white dot for the cursor.
	uint8_t dot[32 * 32 * 4];
	for (int y = 0; y < 32; y++) {
		for (int x = 0; x < 32; x++) {
			float dx = (x - 15.5f) / 14.f;
			float dy = (y - 15.5f) / 14.f;
			float d = dx * dx + dy * dy;
			uint8_t alpha = d <= 1.f ? 255 : 0;
			uint8_t *px = &dot[(y * 32 + x) * 4];
			px[0] = 255;
			px[1] = 255;
			px[2] = 255;
			px[3] = alpha;
		}
	}
	glBindTexture(GL_TEXTURE_2D, g_state.cursor_texture);
	glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
	glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
	glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 32, 32, 0, GL_RGBA, GL_UNSIGNED_BYTE, dot);

	return true;
}

static void
draw_textured_quad(GLuint texture, float x0, float y0, float x1, float y1, float r, float g, float b, float a)
{
	const GLfloat vertices[] = {
	    x0, y1, x1, y1, x0, y0, // first triangle
	    x1, y1, x1, y0, x0, y0, // second triangle
	};
	glUseProgram(g_state.program);
	glActiveTexture(GL_TEXTURE0);
	glBindTexture(GL_TEXTURE_2D, texture);
	glUniform1i(glGetUniformLocation(g_state.program, "u_tex"), 0);
	glUniform4f(glGetUniformLocation(g_state.program, "u_color"), r, g, b, a);
	GLint pos = glGetAttribLocation(g_state.program, "a_pos");
	glEnableVertexAttribArray(pos);
	glVertexAttribPointer(pos, 2, GL_FLOAT, GL_FALSE, 0, vertices);
	glDrawArrays(GL_TRIANGLES, 0, 6);
	glDisableVertexAttribArray(pos);
}

static void
upload_dock_texture_locked(void)
{
	if (!g_state.dock_dirty || g_state.dock_pixels == NULL) {
		return;
	}
	glBindTexture(GL_TEXTURE_2D, g_state.dock_texture);
	glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
	glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
	glTexImage2D(GL_TEXTURE_2D,
	             0,
	             GL_RGBA,
	             g_state.dock_pixels_width,
	             g_state.dock_pixels_height,
	             0,
	             GL_RGBA,
	             GL_UNSIGNED_BYTE,
	             g_state.dock_pixels);
	g_state.dock_dirty = false;
}

// ---------------------------------------------------------------------------
// EGL
// ---------------------------------------------------------------------------

static bool
init_egl(void)
{
	g_state.display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
	if (g_state.display == EGL_NO_DISPLAY) {
		LOGE("eglGetDisplay failed");
		return false;
	}
	if (!eglInitialize(g_state.display, NULL, NULL)) {
		LOGE("eglInitialize failed: 0x%x", eglGetError());
		return false;
	}

	const EGLint config_attribs[] = {
	    EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
	    EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
	    EGL_RED_SIZE, 8,
	    EGL_GREEN_SIZE, 8,
	    EGL_BLUE_SIZE, 8,
	    EGL_ALPHA_SIZE, 8,
	    EGL_NONE,
	};
	EGLint num_configs = 0;
	if (!eglChooseConfig(g_state.display, config_attribs, &g_state.config, 1, &num_configs) || num_configs < 1) {
		LOGE("eglChooseConfig failed: 0x%x", eglGetError());
		return false;
	}

	const EGLint context_attribs[] = {EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE};
	g_state.egl_context =
	    eglCreateContext(g_state.display, g_state.config, EGL_NO_CONTEXT, context_attribs);
	if (g_state.egl_context == EGL_NO_CONTEXT) {
		LOGE("eglCreateContext failed: 0x%x", eglGetError());
		return false;
	}

	const EGLint surface_attribs[] = {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE};
	g_state.surface = eglCreatePbufferSurface(g_state.display, g_state.config, surface_attribs);
	if (g_state.surface == EGL_NO_SURFACE) {
		LOGE("eglCreatePbufferSurface failed: 0x%x", eglGetError());
		return false;
	}

	if (!eglMakeCurrent(g_state.display, g_state.surface, g_state.surface, g_state.egl_context)) {
		LOGE("eglMakeCurrent failed: 0x%x", eglGetError());
		return false;
	}
	return true;
}

static void
teardown_egl(void)
{
	if (g_state.display == EGL_NO_DISPLAY) {
		return;
	}
	eglMakeCurrent(g_state.display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
	if (g_state.surface != EGL_NO_SURFACE) {
		eglDestroySurface(g_state.display, g_state.surface);
		g_state.surface = EGL_NO_SURFACE;
	}
	if (g_state.egl_context != EGL_NO_CONTEXT) {
		eglDestroyContext(g_state.display, g_state.egl_context);
		g_state.egl_context = EGL_NO_CONTEXT;
	}
	eglTerminate(g_state.display);
	g_state.display = EGL_NO_DISPLAY;
}

// ---------------------------------------------------------------------------
// OpenXR bootstrap: negotiate like the Khronos loader would
// ---------------------------------------------------------------------------

static bool
load_runtime(void)
{
	g_state.runtime_so = dlopen(OPENXR_RUNTIME_SO, RTLD_NOW | RTLD_LOCAL);
	if (g_state.runtime_so == NULL) {
		LOGE("dlopen %s failed: %s", OPENXR_RUNTIME_SO, dlerror());
		return false;
	}

	PFN_xrNegotiateLoaderRuntimeInterface negotiate = (PFN_xrNegotiateLoaderRuntimeInterface)dlsym(
	    g_state.runtime_so, "xrNegotiateLoaderRuntimeInterface");
	if (negotiate == NULL) {
		LOGE("runtime does not export xrNegotiateLoaderRuntimeInterface");
		return false;
	}

	XrNegotiateLoaderInfo loader_info = {
	    .structType = XR_LOADER_INTERFACE_STRUCT_LOADER_INFO,
	    .structVersion = XR_LOADER_INFO_STRUCT_VERSION,
	    .structSize = sizeof(loader_info),
	    .minInterfaceVersion = 1,
	    .maxInterfaceVersion = XR_CURRENT_LOADER_RUNTIME_VERSION,
	    .minApiVersion = XR_MAKE_VERSION(1, 0, 0),
	    .maxApiVersion = XR_MAKE_VERSION(1, 1, 0),
	};
	XrNegotiateRuntimeRequest runtime_request = {
	    .structType = XR_LOADER_INTERFACE_STRUCT_RUNTIME_REQUEST,
	    .structVersion = XR_RUNTIME_INFO_STRUCT_VERSION,
	    .structSize = sizeof(runtime_request),
	};
	XrResult xret = negotiate(&loader_info, &runtime_request);
	if (xret != XR_SUCCESS) {
		LOGE("runtime negotiation failed: %d", (int)xret);
		return false;
	}
	g_state.gpa = runtime_request.getInstanceProcAddr;
	LOGI("negotiated with the runtime (api %llu)",
	     (unsigned long long)runtime_request.runtimeApiVersion);
	return true;
}

static bool
load_functions(XrInstance instance)
{
#define LOAD(name)                                                                                                 \
	do {                                                                                                       \
		PFN_xrVoidFunction raw_##name = NULL;                                                               \
		if (g_state.gpa(instance, #name, &raw_##name) != XR_SUCCESS || raw_##name == NULL) {               \
			LOGE("cannot resolve %s", #name);                                                          \
			return false;                                                                              \
		}                                                                                                  \
		fn_##name = (PFN_##name)raw_##name;                                                                \
	} while (false)

	// Global functions resolve with a null instance; instance functions
	// are loaded again in load_session_functions once one exists.
	LOAD(xrInitializeLoaderKHR);
	LOAD(xrEnumerateInstanceExtensionProperties);
	LOAD(xrCreateInstance);
#undef LOAD
	return true;
}

static bool
load_session_functions(void)
{
#define LOAD(name)                                                                                                 \
	do {                                                                                                       \
		PFN_xrVoidFunction raw_##name = NULL;                                                               \
		if (g_state.gpa(g_state.instance, #name, &raw_##name) != XR_SUCCESS || raw_##name == NULL) {        \
			LOGE("cannot resolve %s", #name);                                                          \
			return false;                                                                              \
		}                                                                                                  \
		fn_##name = (PFN_##name)raw_##name;                                                                \
	} while (false)

	LOAD(xrCreateSession);
	LOAD(xrDestroySession);
	LOAD(xrDestroyInstance);
	LOAD(xrGetSystem);
	LOAD(xrGetOpenGLESGraphicsRequirementsKHR);
	LOAD(xrStringToPath);
	LOAD(xrCreateReferenceSpace);
	LOAD(xrDestroySpace);
	LOAD(xrEnumerateSwapchainFormats);
	LOAD(xrCreateSwapchain);
	LOAD(xrDestroySwapchain);
	LOAD(xrEnumerateSwapchainImages);
	LOAD(xrAcquireSwapchainImage);
	LOAD(xrWaitSwapchainImage);
	LOAD(xrReleaseSwapchainImage);
	LOAD(xrCreateActionSet);
	LOAD(xrDestroyActionSet);
	LOAD(xrCreateAction);
	LOAD(xrDestroyAction);
	LOAD(xrSuggestInteractionProfileBindings);
	LOAD(xrAttachSessionActionSets);
	LOAD(xrCreateActionSpace);
	LOAD(xrLocateSpace);
	LOAD(xrSyncActions);
	LOAD(xrGetActionStateFloat);
	LOAD(xrPollEvent);
	LOAD(xrBeginSession);
	LOAD(xrEndSession);
	LOAD(xrRequestExitSession);
	LOAD(xrWaitFrame);
	LOAD(xrBeginFrame);
	LOAD(xrEndFrame);
#undef LOAD
	return true;
}

static bool
have_extension(const char *name, const XrExtensionProperties *props, uint32_t count)
{
	for (uint32_t i = 0; i < count; i++) {
		if (strcmp(props[i].extensionName, name) == 0) {
			return true;
		}
	}
	return false;
}

static bool
init_openxr(void)
{
	// The Android loader init must happen before the instance: the
	// runtime needs the JavaVM and a context for its binder client.
	XrLoaderInitInfoAndroidKHR android_init = {
	    .type = XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR,
	    .next = NULL,
	    .applicationVM = g_state.vm,
	    .applicationContext = g_state.context,
	};
	XrResult xret = fn_xrInitializeLoaderKHR((const XrLoaderInitInfoBaseHeaderKHR *)&android_init);
	if (xret != XR_SUCCESS) {
		LOGE("xrInitializeLoaderKHR failed: %d", (int)xret);
		return false;
	}

	uint32_t ext_count = 0;
	fn_xrEnumerateInstanceExtensionProperties(NULL, 0, &ext_count, NULL);
	XrExtensionProperties *exts = calloc(ext_count, sizeof(*exts));
	for (uint32_t i = 0; i < ext_count; i++) {
		exts[i].type = XR_TYPE_EXTENSION_PROPERTIES;
	}
	fn_xrEnumerateInstanceExtensionProperties(NULL, ext_count, &ext_count, exts);
	const char *wanted[] = {
	    XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME,
	    XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME,
	    XR_EXTX_OVERLAY_EXTENSION_NAME,
	};
	for (size_t i = 0; i < sizeof(wanted) / sizeof(wanted[0]); i++) {
		if (!have_extension(wanted[i], exts, ext_count)) {
			LOGE("runtime does not advertise %s", wanted[i]);
			free(exts);
			return false;
		}
	}
	free(exts);

	XrInstanceCreateInfoAndroidKHR android_ci = {
	    .type = XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR,
	    .next = NULL,
	    .applicationVM = g_state.vm,
	    .applicationActivity = g_state.context,
	};
	XrInstanceCreateInfo ci = {
	    .type = XR_TYPE_INSTANCE_CREATE_INFO,
	    .next = &android_ci,
	    .createFlags = 0,
	    .enabledExtensionCount = 3,
	    .enabledExtensionNames = wanted,
	    .applicationInfo = {
	        .applicationName = "Super Simple Daydream dock",
	        .applicationVersion = 1,
	        .engineName = "ssd",
	        .engineVersion = 1,
	        .apiVersion = XR_API_VERSION_1_0,
	    },
	};
	xret = fn_xrCreateInstance(&ci, &g_state.instance);
	if (xret != XR_SUCCESS) {
		LOGE("xrCreateInstance failed: %d", (int)xret);
		return false;
	}
	LOGI("overlay instance created");

	// Everything else resolves against the instance from here on.
	if (!load_session_functions()) {
		return false;
	}

	XrSystemGetInfo system_info = {
	    .type = XR_TYPE_SYSTEM_GET_INFO,
	    .next = NULL,
	    .formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY,
	};
	xret = fn_xrGetSystem(g_state.instance, &system_info, &g_state.system);
	if (xret != XR_SUCCESS) {
		LOGE("xrGetSystem failed: %d", (int)xret);
		return false;
	}

	// GLES sessions require the requirements call before creation.
	XrGraphicsRequirementsOpenGLESKHR gl_requirements = {
	    .type = XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR,
	};
	xret = fn_xrGetOpenGLESGraphicsRequirementsKHR(g_state.instance, g_state.system, &gl_requirements);
	if (xret != XR_SUCCESS) {
		LOGE("xrGetOpenGLESRequirementsKHR failed: %d", (int)xret);
		return false;
	}
	return true;
}

static bool
create_session(void)
{
	XrGraphicsBindingOpenGLESAndroidKHR gl_binding = {
	    .type = XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR,
	    .next = NULL,
	    .display = g_state.display,
	    .config = g_state.config,
	    .context = g_state.egl_context,
	};
	XrSessionCreateInfoOverlayEXTX overlay_info = {
	    .type = XR_TYPE_SESSION_CREATE_INFO_OVERLAY_EXTX,
	    .next = NULL,
	    .createFlags = 0,
	    // Positive z: the multi compositor sorts clients by z and puts
	    // the primary app at the very bottom.
	    .sessionLayersPlacement = 1,
	};
	gl_binding.next = &overlay_info;

	XrSessionCreateInfo sci = {
	    .type = XR_TYPE_SESSION_CREATE_INFO,
	    .next = &gl_binding,
	    .createFlags = 0,
	    .systemId = g_state.system,
	};
	XrResult xret = fn_xrCreateSession(g_state.instance, &sci, &g_state.session);
	if (xret != XR_SUCCESS) {
		LOGE("xrCreateSession (overlay) failed: %d", (int)xret);
		return false;
	}

	XrReferenceSpaceCreateInfo stage_info = {
	    .type = XR_TYPE_REFERENCE_SPACE_CREATE_INFO,
	    .next = NULL,
	    .referenceSpaceType = XR_REFERENCE_SPACE_TYPE_STAGE,
	    .poseInReferenceSpace = {{0.f, 0.f, 0.f, 1.f}, {0.f, 0.f, 0.f}},
	};
	xret = fn_xrCreateReferenceSpace(g_state.session, &stage_info, &g_state.stage);
	if (xret != XR_SUCCESS) {
		LOGE("xrCreateReferenceSpace failed: %d", (int)xret);
		return false;
	}

	// Input: aim pose + trigger from both hands on the touch profile.
	XrActionSetCreateInfo asci = {
	    .type = XR_TYPE_ACTION_SET_CREATE_INFO,
	    .next = NULL,
	    .actionSetName = "dock",
	    .localizedActionSetName = "Dock controls",
	};
	xret = fn_xrCreateActionSet(g_state.instance, &asci, &g_state.action_set);
	if (xret != XR_SUCCESS) {
		LOGE("xrCreateActionSet failed: %d", (int)xret);
		return false;
	}

	XrPath hand_paths[2] = {XR_NULL_PATH, XR_NULL_PATH};
	fn_xrStringToPath(g_state.instance, "/user/hand/left", &hand_paths[0]);
	fn_xrStringToPath(g_state.instance, "/user/hand/right", &hand_paths[1]);

	XrActionCreateInfo aim_ci = {
	    .type = XR_TYPE_ACTION_CREATE_INFO,
	    .next = NULL,
	    .actionName = "aim",
	    .actionType = XR_ACTION_TYPE_POSE_INPUT,
	    .countSubactionPaths = 2,
	    .subactionPaths = hand_paths,
	    .localizedActionName = "Aim",
	};
	XrActionCreateInfo trigger_ci = {
	    .type = XR_TYPE_ACTION_CREATE_INFO,
	    .next = NULL,
	    .actionName = "trigger",
	    .actionType = XR_ACTION_TYPE_FLOAT_INPUT,
	    .countSubactionPaths = 2,
	    .subactionPaths = hand_paths,
	    .localizedActionName = "Trigger",
	};
	fn_xrCreateAction(g_state.action_set, &aim_ci, &g_state.aim_action);
	fn_xrCreateAction(g_state.action_set, &trigger_ci, &g_state.trigger_action);

	XrPath profile = XR_NULL_PATH;
	fn_xrStringToPath(g_state.instance, "/interaction_profiles/oculus/touch_controller", &profile);
	XrPath aim_path[2], trigger_path[2];
	fn_xrStringToPath(g_state.instance, "/user/hand/left/input/aim/pose", &aim_path[0]);
	fn_xrStringToPath(g_state.instance, "/user/hand/right/input/aim/pose", &aim_path[1]);
	fn_xrStringToPath(g_state.instance, "/user/hand/left/input/trigger/value", &trigger_path[0]);
	fn_xrStringToPath(g_state.instance, "/user/hand/right/input/trigger/value", &trigger_path[1]);

	XrActionSuggestedBinding bindings[4] = {
	    {.action = g_state.aim_action, .binding = aim_path[0]},
	    {.action = g_state.aim_action, .binding = aim_path[1]},
	    {.action = g_state.trigger_action, .binding = trigger_path[0]},
	    {.action = g_state.trigger_action, .binding = trigger_path[1]},
	};
	XrInteractionProfileSuggestedBinding sb = {
	    .type = XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING,
	    .next = NULL,
	    .interactionProfile = profile,
	    .countSuggestedBindings = 4,
	    .suggestedBindings = bindings,
	};
	xret = fn_xrSuggestInteractionProfileBindings(g_state.instance, &sb);
	if (xret != XR_SUCCESS) {
		LOGW("suggest bindings failed: %d", (int)xret); // non fatal, input is dead then
	}

	XrSessionActionSetsAttachInfo attach = {
	    .type = XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO,
	    .next = NULL,
	    .countActionSets = 1,
	    .actionSets = &g_state.action_set,
	};
	xret = fn_xrAttachSessionActionSets(g_state.session, &attach);
	if (xret != XR_SUCCESS) {
		LOGE("attach action sets failed: %d", (int)xret);
		return false;
	}

	for (int i = 0; i < 2; i++) {
		XrActionSpaceCreateInfo aci = {
		    .type = XR_TYPE_ACTION_SPACE_CREATE_INFO,
		    .next = NULL,
		    .action = g_state.aim_action,
		    .subactionPath = hand_paths[i],
		    .poseInActionSpace = {{0.f, 0.f, 0.f, 1.f}, {0.f, 0.f, 0.f}},
		};
		xret = fn_xrCreateActionSpace(g_state.session, &aci, &g_state.aim_space[i]);
		if (xret != XR_SUCCESS) {
			LOGE("xrCreateActionSpace failed: %d", (int)xret);
			return false;
		}
	}

	// The swapchain the dock is rendered into. GLES swapchains carry
	// GL enums; pick the first of sRGB RGBA8 or RGBA8 the runtime lists.
	uint32_t format_count = 0;
	fn_xrEnumerateSwapchainFormats(g_state.session, 0, &format_count, NULL);
	int64_t *formats = calloc(format_count, sizeof(*formats));
	fn_xrEnumerateSwapchainFormats(g_state.session, format_count, &format_count, formats);
	const int64_t wanted_formats[] = {SSD_GL_SRGB8_ALPHA8, SSD_GL_RGBA8};
	int64_t chosen_format = 0;
	for (size_t w = 0; w < sizeof(wanted_formats) / sizeof(wanted_formats[0]) && chosen_format == 0; w++) {
		for (uint32_t i = 0; i < format_count; i++) {
			if (formats[i] == wanted_formats[w]) {
				chosen_format = formats[i];
				break;
			}
		}
	}
	free(formats);
	if (chosen_format == 0) {
		LOGE("runtime does not support GL_(SRGB8_)ALPHA8 swapchains");
		return false;
	}

	XrSwapchainCreateInfo scci = {
	    .type = XR_TYPE_SWAPCHAIN_CREATE_INFO,
	    .next = NULL,
	    .createFlags = 0,
	    .usageFlags = XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT | XR_SWAPCHAIN_USAGE_SAMPLED_BIT,
	    .format = chosen_format,
	    .sampleCount = 1,
	    .width = DOCK_WIDTH_PX,
	    .height = DOCK_HEIGHT_PX,
	    .faceCount = 1,
	    .arraySize = 1,
	    .mipCount = 1,
	};
	xret = fn_xrCreateSwapchain(g_state.session, &scci, &g_state.swapchain);
	if (xret != XR_SUCCESS) {
		LOGE("xrCreateSwapchain failed: %d", (int)xret);
		return false;
	}

	XrSwapchainImageOpenGLESKHR images[SWAPCHAIN_IMAGE_COUNT];
	memset(images, 0, sizeof(images));
	for (uint32_t i = 0; i < SWAPCHAIN_IMAGE_COUNT; i++) {
		images[i].type = XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR;
	}
	uint32_t image_count = 0;
	xret = fn_xrEnumerateSwapchainImages(g_state.swapchain, SWAPCHAIN_IMAGE_COUNT, &image_count, (XrSwapchainImageBaseHeader *)images);
	if (xret != XR_SUCCESS || image_count == 0) {
		LOGE("xrEnumerateSwapchainImages failed: %d", (int)xret);
		return false;
	}
	g_state.swapchain_length = image_count < SWAPCHAIN_IMAGE_COUNT ? image_count : SWAPCHAIN_IMAGE_COUNT;
	glGenFramebuffers(g_state.swapchain_length, g_state.swapchain_fbos);
	for (uint32_t i = 0; i < g_state.swapchain_length; i++) {
		glBindFramebuffer(GL_FRAMEBUFFER, g_state.swapchain_fbos[i]);
		glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, images[i].image, 0);
	}
	glBindFramebuffer(GL_FRAMEBUFFER, 0);

	LOGI("overlay session ready with %u swapchain images", g_state.swapchain_length);
	return true;
}

// ---------------------------------------------------------------------------
// Frame loop
// ---------------------------------------------------------------------------

static void
handle_events(void)
{
	for (int i = 0; i < 16; i++) {
		XrEventDataBuffer event = {.type = XR_TYPE_EVENT_DATA_BUFFER};
		XrResult xret = fn_xrPollEvent(g_state.instance, &event);
		if (xret != XR_SUCCESS) {
			return;
		}
		const XrEventDataBaseHeader *base = (const XrEventDataBaseHeader *)&event;
		switch (base->type) {
		case XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED: {
			const XrEventDataSessionStateChanged *changed =
			    (const XrEventDataSessionStateChanged *)base;
			LOGI("session state -> %d", (int)changed->state);
			switch (changed->state) {
			case XR_SESSION_STATE_READY:
				if (!g_state.session_begun) {
					XrSessionBeginInfo begin_info = {
					    .type = XR_TYPE_SESSION_BEGIN_INFO,
					    .next = NULL,
					    .primaryViewConfigurationType =
					        XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO,
					};
					XrResult begin_result = fn_xrBeginSession(g_state.session, &begin_info);
					if (begin_result == XR_SUCCESS) {
						g_state.session_begun = true;
						g_state.session_running = true;
						LOGI("overlay session begun");
					} else {
						LOGE("xrBeginSession failed: %d", (int)begin_result);
					}
				}
				break;
			case XR_SESSION_STATE_STOPPING:
				if (g_state.session_begun) {
					fn_xrEndSession(g_state.session);
					g_state.session_begun = false;
					g_state.session_running = false;
				}
				break;
			case XR_SESSION_STATE_EXITING:
			case XR_SESSION_STATE_LOSS_PENDING:
				g_state.running = false;
				break;
			default: break;
			}
			break;
		}
		default: break;
		}
	}
}

/*!
 * Intersects the aim ray with the dock quad and returns the normalized
 * cursor position (0..1, y from the top) plus whether the hit is inside.
 */
static bool
cursor_from_aim(XrTime time, float *out_u, float *out_v)
{
	fn_xrSyncActions(g_state.session,
	                 &(XrActionsSyncInfo){
	                     .type = XR_TYPE_ACTIONS_SYNC_INFO,
	                     .next = NULL,
	                     .countActiveActionSets = 1,
	                     .activeActionSets = &(XrActiveActionSet){.actionSet = g_state.action_set, .subactionPath = XR_NULL_PATH},
	                 });

	for (int hand = 0; hand < 2; hand++) {
		XrSpaceLocation location = {.type = XR_TYPE_SPACE_LOCATION};
		if (fn_xrLocateSpace(g_state.aim_space[hand], g_state.stage, time, &location) != XR_SUCCESS) {
			continue;
		}
		if ((location.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) == 0 ||
		    (location.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) == 0) {
			continue;
		}

		// The aim direction is -Z of the pose orientation
		// (q * (0, 0, -1) * q^-1, expanded).
		const XrQuaternionf *q = &location.pose.orientation;
		float rx = -2.f * (q->w * q->y + q->x * q->z);
		float ry = 2.f * (q->w * q->x - q->y * q->z);
		float rz = -1.f + 2.f * (q->x * q->x + q->y * q->y);

		// Intersect with the plane z = dock_z (the quad faces +Z).
		float dz = DOCK_POSE.position.z - location.pose.position.z;
		if (rz >= -0.0001f) {
			continue; // pointing away from the dock
		}
		float t = dz / rz;
		if (t < 0.f) {
			continue;
		}
		float hit_x = location.pose.position.x + t * rx;
		float hit_y = location.pose.position.y + t * ry;

		float u = (hit_x - DOCK_POSE.position.x) / DOCK_WIDTH_M + 0.5f;
		float v = 0.5f - (hit_y - DOCK_POSE.position.y) / DOCK_HEIGHT_M;
		if (u < 0.f || u > 1.f || v < 0.f || v > 1.f) {
			continue; // outside the quad, try the other hand
		}
		*out_u = u;
		*out_v = v;
		return true;
	}
	return false;
}

static int
region_at(float u, float v)
{
	pthread_mutex_lock(&g_state.content_mutex);
	int found = -1;
	for (int i = 0; i < g_state.region_count; i++) {
		if (u >= g_state.regions[i][0] && u <= g_state.regions[i][2] && v >= g_state.regions[i][1] &&
		    v <= g_state.regions[i][3]) {
			found = i;
			break;
		}
	}
	pthread_mutex_unlock(&g_state.content_mutex);
	return found;
}

static void
notify_click(int region)
{
	JNIEnv *env = NULL;
	if ((*g_state.vm)->AttachCurrentThread(g_state.vm, &env, NULL) != JNI_OK || env == NULL) {
		return;
	}
	jclass klass = (*env)->GetObjectClass(env, g_state.controller);
	jmethodID method = (*env)->GetMethodID(env, klass, "onDockClick", "(I)V");
	if (method != NULL) {
		(*env)->CallVoidMethod(env, g_state.controller, method, region);
	}
	(*g_state.vm)->DetachCurrentThread(g_state.vm);
}

static void
frame_loop(void)
{
	while (g_state.running) {
		handle_events();
		if (!g_state.session_running) {
			usleep(50 * 1000);
			continue;
		}

		XrFrameWaitInfo wait_info = {.type = XR_TYPE_FRAME_WAIT_INFO, .next = NULL};
		XrFrameState frame_state = {.type = XR_TYPE_FRAME_STATE};
		XrResult wait_result = fn_xrWaitFrame(g_state.session, &wait_info, &frame_state);
		if (wait_result != XR_SUCCESS) {
			LOGE("xrWaitFrame failed: %d", (int)wait_result);
			usleep(50 * 1000);
			continue;
		}
		XrFrameBeginInfo begin_info = {.type = XR_TYPE_FRAME_BEGIN_INFO, .next = NULL};
		if (fn_xrBeginFrame(g_state.session, &begin_info) != XR_SUCCESS) {
			continue;
		}

		pthread_mutex_lock(&g_state.content_mutex);
		bool visible = g_state.visible;
		pthread_mutex_unlock(&g_state.content_mutex);

		XrCompositionLayerQuad quad = {0};
		const XrCompositionLayerBaseHeader *layers[1] = {(const XrCompositionLayerBaseHeader *)&quad};
		uint32_t layer_count = 0;

		if (visible) {
			float u = 0.5f, v = 0.5f;
			bool hit = cursor_from_aim(frame_state.predictedDisplayTime, &u, &v);

			// Trigger rising edge inside a region is a click.
			XrActionStateGetInfo get_info = {
			    .type = XR_TYPE_ACTION_STATE_GET_INFO,
			    .next = NULL,
			    .action = g_state.trigger_action,
			};
			XrActionStateFloat trigger = {.type = XR_TYPE_ACTION_STATE_FLOAT};
			fn_xrGetActionStateFloat(g_state.session, &get_info, &trigger);
			if (trigger.isActive && trigger.currentState > 0.5f && g_state.last_trigger <= 0.5f && hit) {
				int region = region_at(u, v);
				if (region >= 0) {
					notify_click(region);
				}
			}
			g_state.last_trigger = trigger.currentState;

			// Draw the dock into the swapchain.
			uint32_t image_index = 0;
			XrSwapchainImageAcquireInfo acquire = {.type = XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO, .next = NULL};
			if (fn_xrAcquireSwapchainImage(g_state.swapchain, &acquire, &image_index) == XR_SUCCESS) {
				XrSwapchainImageWaitInfo swait = {
				    .type = XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO,
				    .next = NULL,
				    .timeout = 1000 * 1000 * 100,
				};
				if (fn_xrWaitSwapchainImage(g_state.swapchain, &swait) == XR_SUCCESS) {
					glBindFramebuffer(GL_FRAMEBUFFER, g_state.swapchain_fbos[image_index]);
					glViewport(0, 0, DOCK_WIDTH_PX, DOCK_HEIGHT_PX);
					glClearColor(0.f, 0.f, 0.f, 0.f);
					glClear(GL_COLOR_BUFFER_BIT);
					glDisable(GL_DEPTH_TEST);
					glEnable(GL_BLEND);
					glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

					pthread_mutex_lock(&g_state.content_mutex);
					upload_dock_texture_locked();
					pthread_mutex_unlock(&g_state.content_mutex);

					draw_textured_quad(g_state.dock_texture, -1.f, -1.f, 1.f, 1.f, 1.f, 1.f, 1.f, 1.f);
					if (hit) {
						// Cursor: a 48px dot at the hit point.
						float cx = u * 2.f - 1.f;
						float cy = 1.f - v * 2.f;
						float half = 48.f / DOCK_WIDTH_PX;
						draw_textured_quad(g_state.cursor_texture,
						                   cx - half,
						                   cy - half,
						                   cx + half,
						                   cy + half,
						                   1.f,
						                   1.f,
						                   1.f,
						                   1.f);
					}

					glBindFramebuffer(GL_FRAMEBUFFER, 0);
					XrSwapchainImageReleaseInfo release = {
					    .type = XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO,
					    .next = NULL,
					};
					fn_xrReleaseSwapchainImage(g_state.swapchain, &release);
				}
			}

			quad.type = XR_TYPE_COMPOSITION_LAYER_QUAD;
			quad.layerFlags = XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
			quad.space = g_state.stage;
			quad.eyeVisibility = XR_EYE_VISIBILITY_BOTH;
			quad.subImage.swapchain = g_state.swapchain;
			quad.subImage.imageRect.offset = (XrOffset2Di){.x = 0, .y = 0};
			quad.subImage.imageRect.extent =
			    (XrExtent2Di){.width = DOCK_WIDTH_PX, .height = DOCK_HEIGHT_PX};
			quad.subImage.imageArrayIndex = 0;
			quad.pose = DOCK_POSE;
			quad.size.width = DOCK_WIDTH_M;
			quad.size.height = DOCK_HEIGHT_M;
			layer_count = 1;
		}

		XrFrameEndInfo end_info = {
		    .type = XR_TYPE_FRAME_END_INFO,
		    .next = NULL,
		    .displayTime = frame_state.predictedDisplayTime,
		    .environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE,
		    .layerCount = layer_count,
		    .layers = layers,
		};
		fn_xrEndFrame(g_state.session, &end_info);
	}
}

// ---------------------------------------------------------------------------
// Lifecycle
// ---------------------------------------------------------------------------

static void
destroy_session(void)
{
	if (g_state.session_begun) {
		fn_xrEndSession(g_state.session);
		g_state.session_begun = false;
	}
	if (g_state.swapchain != XR_NULL_HANDLE) {
		glDeleteFramebuffers(g_state.swapchain_length, g_state.swapchain_fbos);
		fn_xrDestroySwapchain(g_state.swapchain);
		g_state.swapchain = XR_NULL_HANDLE;
	}
	for (int i = 0; i < 2; i++) {
		if (g_state.aim_space[i] != XR_NULL_HANDLE) {
			fn_xrDestroySpace(g_state.aim_space[i]);
			g_state.aim_space[i] = XR_NULL_HANDLE;
		}
	}
	if (g_state.trigger_action != XR_NULL_HANDLE) {
		fn_xrDestroyAction(g_state.trigger_action);
		g_state.trigger_action = XR_NULL_HANDLE;
	}
	if (g_state.aim_action != XR_NULL_HANDLE) {
		fn_xrDestroyAction(g_state.aim_action);
		g_state.aim_action = XR_NULL_HANDLE;
	}
	if (g_state.action_set != XR_NULL_HANDLE) {
		fn_xrDestroyActionSet(g_state.action_set);
		g_state.action_set = XR_NULL_HANDLE;
	}
	if (g_state.stage != XR_NULL_HANDLE) {
		fn_xrDestroySpace(g_state.stage);
		g_state.stage = XR_NULL_HANDLE;
	}
	if (g_state.session != XR_NULL_HANDLE) {
		fn_xrDestroySession(g_state.session);
		g_state.session = XR_NULL_HANDLE;
	}
}

static void *
overlay_thread(void *unused)
{
	(void)unused;

	if (!init_egl()) {
		LOGE("overlay: EGL init failed");
		return NULL;
	}
	if (!init_gl()) {
		LOGE("overlay: GL init failed");
		return NULL;
	}
	if (!load_runtime() || !load_functions(XR_NULL_HANDLE)) {
		LOGE("overlay: runtime loading failed");
		return NULL;
	}
	if (!init_openxr() || !create_session()) {
		LOGE("overlay: OpenXR init failed");
		return NULL;
	}

	LOGI("overlay running");
	frame_loop();

	destroy_session();
	if (g_state.instance != XR_NULL_HANDLE) {
		fn_xrDestroyInstance(g_state.instance);
		g_state.instance = XR_NULL_HANDLE;
	}
	glDeleteTextures(1, &g_state.dock_texture);
	glDeleteTextures(1, &g_state.cursor_texture);
	teardown_egl();
	LOGI("overlay stopped");
	return NULL;
}

// ---------------------------------------------------------------------------
// JNI surface
// ---------------------------------------------------------------------------

static void
free_global_refs(JNIEnv *env)
{
	if (g_state.controller != NULL) {
		(*env)->DeleteGlobalRef(env, g_state.controller);
		g_state.controller = NULL;
	}
	if (g_state.context != NULL) {
		(*env)->DeleteGlobalRef(env, g_state.context);
		g_state.context = NULL;
	}
}

JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_overlay_OverlayController_nativeStart(JNIEnv *env, jobject thiz, jobject context)
{
	if (g_state.running) {
		return;
	}
	memset(&g_state, 0, sizeof(g_state)); // fields are reset below
	(*env)->GetJavaVM(env, &g_state.vm);
	g_state.controller = (*env)->NewGlobalRef(env, thiz);
	g_state.context = (*env)->NewGlobalRef(env, context);
	pthread_mutex_init(&g_state.content_mutex, NULL);
	g_state.dock_dirty = true;
	g_state.running = true;

	if (pthread_create(&g_state.thread, NULL, overlay_thread, NULL) != 0) {
		LOGE("pthread_create failed");
		g_state.running = false;
		free_global_refs(env);
		pthread_mutex_destroy(&g_state.content_mutex);
	}
}

JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_overlay_OverlayController_nativeStop(JNIEnv *env, jobject thiz)
{
	(void)thiz;
	if (!g_state.running) {
		return;
	}
	g_state.running = false;
	pthread_join(g_state.thread, NULL);
	pthread_mutex_destroy(&g_state.content_mutex);
	free_global_refs(env);
	g_state.vm = NULL;
}

JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_overlay_OverlayController_nativeSetVisible(JNIEnv *env, jobject thiz, jboolean visible)
{
	(void)env;
	(void)thiz;
	if (!g_state.running) {
		return;
	}
	pthread_mutex_lock(&g_state.content_mutex);
	g_state.visible = visible;
	pthread_mutex_unlock(&g_state.content_mutex);
}

JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_overlay_OverlayController_nativeSetDockBitmap(
    JNIEnv *env, jobject thiz, jint width, jint height, jintArray pixels)
{
	(void)thiz;
	if (!g_state.running) {
		return;
	}
	jint *array = (*env)->GetIntArrayElements(env, pixels, NULL);
	if (array == NULL) {
		return;
	}
	size_t count = (size_t)width * height;
	uint32_t *rgba = malloc(count * 4);
	for (size_t i = 0; i < count; i++) {
		uint32_t p = (uint32_t)array[i];
		rgba[i] = ((p >> 16) & 0xff) | ((p & 0xff) << 16) | (p & 0xff00ff00); // ARGB -> RGBA8888
	}
	(*env)->ReleaseIntArrayElements(env, pixels, array, JNI_ABORT);

	pthread_mutex_lock(&g_state.content_mutex);
	free(g_state.dock_pixels);
	g_state.dock_pixels = rgba;
	g_state.dock_pixels_width = width;
	g_state.dock_pixels_height = height;
	g_state.dock_dirty = true;
	pthread_mutex_unlock(&g_state.content_mutex);
}

JNIEXPORT void JNICALL
Java_org_supersimpledaydream_app_overlay_OverlayController_nativeSetDockRegions(
    JNIEnv *env, jobject thiz, jfloatArray regions)
{
	(void)thiz;
	if (!g_state.running) {
		return;
	}
	jsize count = (*env)->GetArrayLength(env, regions) / 4;
	if (count > DOCK_MAX_REGIONS) {
		count = DOCK_MAX_REGIONS;
	}
	jfloat *array = (*env)->GetFloatArrayElements(env, regions, NULL);
	pthread_mutex_lock(&g_state.content_mutex);
	g_state.region_count = count;
	for (int i = 0; i < count; i++) {
		g_state.regions[i][0] = array[i * 4 + 0];
		g_state.regions[i][1] = array[i * 4 + 1];
		g_state.regions[i][2] = array[i * 4 + 2];
		g_state.regions[i][3] = array[i * 4 + 3];
	}
	pthread_mutex_unlock(&g_state.content_mutex);
	(*env)->ReleaseFloatArrayElements(env, regions, array, JNI_ABORT);
}
