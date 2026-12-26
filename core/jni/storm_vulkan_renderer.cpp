#ifdef ANDROID

#define VK_USE_PLATFORM_ANDROID_KHR 1
#define VK_NO_PROTOTYPES 1
#include <vulkan/vulkan.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <android/api-level.h>
#include <dlfcn.h>

#if defined(STORM_ENABLE_ADRENOTOOLS) && defined(__aarch64__)
#include <adrenotools/driver.h>
#endif

#include "storm_saturn_core.h"
#include "storm_postprocess.hpp"
#include "storm_vulkan_shaders_spv.h"
#include "storm_vk_present_spv.h"

#include <algorithm>
#include <array>
#include <atomic>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <type_traits>
#include <vector>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "StormSaturnVulkan", __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "StormSaturnVulkan", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "StormSaturnVulkan", __VA_ARGS__)

namespace storm {

extern bool librashader_has_preset();
extern bool librashader_apply_vk(VkInstance instance, VkPhysicalDevice phys, VkDevice device, VkQueue queue,
                                 PFN_vkGetInstanceProcAddr vk_entry, VkCommandBuffer cmd,
                                 VkImage src_img, VkFormat src_fmt, uint32_t src_w, uint32_t src_h,
                                 VkImage dst_img, VkFormat dst_fmt, uint32_t dst_w, uint32_t dst_h,
                                 uint32_t frames_in_flight, int rotation_deg);
extern void librashader_reset_vk();

namespace {

using PFN_vk_icdNegotiateLoaderICDInterfaceVersion = VkResult(VKAPI_PTR*)(uint32_t*);

static bool contains_ci(const std::string& haystack, const char* needle) {
    if (!needle || !needle[0]) return false;
    std::string h = haystack;
    std::string n(needle);
    for (char& c : h) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    for (char& c : n) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return h.find(n) != std::string::npos;
}

static void split_dir_and_file(const std::string& full_path, std::string& out_dir, std::string& out_name) {
    auto slash = full_path.find_last_of('/');
    if (slash == std::string::npos) {
        out_dir.clear();
        out_name = full_path;
    } else {
        out_dir = full_path.substr(0, slash + 1);
        out_name = full_path.substr(slash + 1);
    }
}

static std::string format_vk_version(uint32_t ver) {
    uint32_t major = (ver >> 22) & 0x7Fu;
    uint32_t minor = (ver >> 12) & 0x3FFu;
    uint32_t patch = ver & 0xFFFu;
    char buf[32];
    std::snprintf(buf, sizeof(buf), "%u.%u.%u", major, minor, patch);
    return buf;
}

static float halton_seq(int index, int base) {
    float f = 1.0f;
    float r = 0.0f;
    int i = index;
    while (i > 0) {
        f /= static_cast<float>(base);
        r += f * static_cast<float>(i % base);
        i /= base;
    }
    return r;
}

struct VkPushConstants {
    float p0[4];
    float p1[4];
    float p2[4];
};

struct VkPresentPushConstants {
    float p0[4];
    float p1[4];
};

inline void safe_close_vk_lib(void*& lib, bool is_custom_driver) {
    if (!lib) return;
    // Never dlclose custom Mesa/Turnip/MaliSX2/adrenotools ICDs (background util_queue threads crash if unmapped).
    if (!is_custom_driver) {
        dlclose(lib);
    }
    lib = nullptr;
}

struct VkFuncs {
    void* lib = nullptr;
    bool using_custom_driver = false;
    bool using_direct_icd = false;

    // Global / Instance
    PFN_vkGetInstanceProcAddr getInstanceProcAddr = nullptr;
    PFN_vkGetDeviceProcAddr getDeviceProcAddr = nullptr;
    PFN_vkEnumerateInstanceExtensionProperties enumerateInstanceExtensionProperties = nullptr;
    PFN_vkCreateInstance createInstance = nullptr;
    PFN_vkDestroyInstance destroyInstance = nullptr;
    PFN_vkEnumeratePhysicalDevices enumeratePhysicalDevices = nullptr;
    PFN_vkEnumerateDeviceExtensionProperties enumerateDeviceExtensionProperties = nullptr;
    PFN_vkGetPhysicalDeviceProperties getPhysicalDeviceProperties = nullptr;
    PFN_vkGetPhysicalDeviceProperties2 getPhysicalDeviceProperties2 = nullptr;
    PFN_vkGetPhysicalDeviceMemoryProperties getPhysicalDeviceMemoryProperties = nullptr;
    PFN_vkGetPhysicalDeviceFormatProperties getPhysicalDeviceFormatProperties = nullptr;
    PFN_vkGetPhysicalDeviceQueueFamilyProperties getPhysicalDeviceQueueFamilyProperties = nullptr;
    PFN_vkCreateDevice createDevice = nullptr;
    PFN_vkCreateAndroidSurfaceKHR createAndroidSurfaceKHR = nullptr;
    PFN_vkDestroySurfaceKHR destroySurfaceKHR = nullptr;
    PFN_vkGetPhysicalDeviceSurfaceSupportKHR getPhysicalDeviceSurfaceSupportKHR = nullptr;
    PFN_vkGetPhysicalDeviceSurfaceCapabilitiesKHR getPhysicalDeviceSurfaceCapabilitiesKHR = nullptr;
    PFN_vkGetPhysicalDeviceSurfaceFormatsKHR getPhysicalDeviceSurfaceFormatsKHR = nullptr;
    PFN_vkGetPhysicalDeviceSurfacePresentModesKHR getPhysicalDeviceSurfacePresentModesKHR = nullptr;

    // Device-level (loaded via vkGetDeviceProcAddr)
    PFN_vkDestroyDevice destroyDevice = nullptr;
    PFN_vkGetDeviceQueue getDeviceQueue = nullptr;
    PFN_vkDeviceWaitIdle deviceWaitIdle = nullptr;
    PFN_vkCreateSwapchainKHR createSwapchainKHR = nullptr;
    PFN_vkDestroySwapchainKHR destroySwapchainKHR = nullptr;
    PFN_vkGetSwapchainImagesKHR getSwapchainImagesKHR = nullptr;
    PFN_vkAcquireNextImageKHR acquireNextImageKHR = nullptr;
    PFN_vkQueuePresentKHR queuePresentKHR = nullptr;
    PFN_vkCreateCommandPool createCommandPool = nullptr;
    PFN_vkDestroyCommandPool destroyCommandPool = nullptr;
    PFN_vkAllocateCommandBuffers allocateCommandBuffers = nullptr;
    PFN_vkResetCommandBuffer resetCommandBuffer = nullptr;
    PFN_vkBeginCommandBuffer beginCommandBuffer = nullptr;
    PFN_vkEndCommandBuffer endCommandBuffer = nullptr;
    PFN_vkQueueSubmit queueSubmit = nullptr;
    PFN_vkCreateSemaphore createSemaphore = nullptr;
    PFN_vkDestroySemaphore destroySemaphore = nullptr;
    PFN_vkCreateFence createFence = nullptr;
    PFN_vkDestroyFence destroyFence = nullptr;
    PFN_vkWaitForFences waitForFences = nullptr;
    PFN_vkResetFences resetFences = nullptr;
    PFN_vkCreateBuffer createBuffer = nullptr;
    PFN_vkDestroyBuffer destroyBuffer = nullptr;
    PFN_vkGetBufferMemoryRequirements getBufferMemoryRequirements = nullptr;
    PFN_vkBindBufferMemory bindBufferMemory = nullptr;
    PFN_vkCreateImage createImage = nullptr;
    PFN_vkDestroyImage destroyImage = nullptr;
    PFN_vkGetImageMemoryRequirements getImageMemoryRequirements = nullptr;
    PFN_vkBindImageMemory bindImageMemory = nullptr;
    PFN_vkCreateImageView createImageView = nullptr;
    PFN_vkDestroyImageView destroyImageView = nullptr;
    PFN_vkCreateSampler createSampler = nullptr;
    PFN_vkDestroySampler destroySampler = nullptr;
    PFN_vkCreateRenderPass createRenderPass = nullptr;
    PFN_vkDestroyRenderPass destroyRenderPass = nullptr;
    PFN_vkCreateFramebuffer createFramebuffer = nullptr;
    PFN_vkDestroyFramebuffer destroyFramebuffer = nullptr;
    PFN_vkCreateDescriptorSetLayout createDescriptorSetLayout = nullptr;
    PFN_vkDestroyDescriptorSetLayout destroyDescriptorSetLayout = nullptr;
    PFN_vkCreateDescriptorPool createDescriptorPool = nullptr;
    PFN_vkDestroyDescriptorPool destroyDescriptorPool = nullptr;
    PFN_vkAllocateDescriptorSets allocateDescriptorSets = nullptr;
    PFN_vkUpdateDescriptorSets updateDescriptorSets = nullptr;
    PFN_vkCreatePipelineLayout createPipelineLayout = nullptr;
    PFN_vkDestroyPipelineLayout destroyPipelineLayout = nullptr;
    PFN_vkCreatePipelineCache createPipelineCache = nullptr;
    PFN_vkDestroyPipelineCache destroyPipelineCache = nullptr;
    PFN_vkGetPipelineCacheData getPipelineCacheData = nullptr;
    PFN_vkCreateShaderModule createShaderModule = nullptr;
    PFN_vkDestroyShaderModule destroyShaderModule = nullptr;
    PFN_vkCreateGraphicsPipelines createGraphicsPipelines = nullptr;
    PFN_vkDestroyPipeline destroyPipeline = nullptr;
    PFN_vkAllocateMemory allocateMemory = nullptr;
    PFN_vkFreeMemory freeMemory = nullptr;
    PFN_vkMapMemory mapMemory = nullptr;
    PFN_vkUnmapMemory unmapMemory = nullptr;
    PFN_vkCmdPipelineBarrier cmdPipelineBarrier = nullptr;
    PFN_vkCmdCopyBufferToImage cmdCopyBufferToImage = nullptr;
    PFN_vkCmdCopyImage cmdCopyImage = nullptr;
    PFN_vkCmdBlitImage cmdBlitImage = nullptr;
    PFN_vkCmdClearColorImage cmdClearColorImage = nullptr;
    PFN_vkCmdBeginRenderPass cmdBeginRenderPass = nullptr;
    PFN_vkCmdEndRenderPass cmdEndRenderPass = nullptr;
    PFN_vkCmdBindPipeline cmdBindPipeline = nullptr;
    PFN_vkCmdBindDescriptorSets cmdBindDescriptorSets = nullptr;
    PFN_vkCmdSetViewport cmdSetViewport = nullptr;
    PFN_vkCmdSetScissor cmdSetScissor = nullptr;
    PFN_vkCmdPushConstants cmdPushConstants = nullptr;
    PFN_vkCmdDraw cmdDraw = nullptr;

    // Tier 2: Direct ICD dlopen (PanVK / Mesa / Turnip / malisx2 with vk_icdGetInstanceProcAddr)
    static void* try_open_direct_icd(const std::string& driver_path, PFN_vkGetInstanceProcAddr& out_get) {
        out_get = nullptr;
        if (driver_path.empty()) return nullptr;
        void* h = dlopen(driver_path.c_str(), RTLD_NOW | RTLD_LOCAL);
        if (!h) return nullptr;

        auto get = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(h, "vk_icdGetInstanceProcAddr"));
        if (!get) {
            safe_close_vk_lib(h, true);
            return nullptr;
        }
        auto negotiate = reinterpret_cast<PFN_vk_icdNegotiateLoaderICDInterfaceVersion>(
            dlsym(h, "vk_icdNegotiateLoaderICDInterfaceVersion"));
        if (!negotiate) {
            negotiate = reinterpret_cast<PFN_vk_icdNegotiateLoaderICDInterfaceVersion>(
                get(VK_NULL_HANDLE, "vk_icdNegotiateLoaderICDInterfaceVersion"));
        }
        uint32_t iface_ver = 5;
        if (negotiate && (negotiate(&iface_ver) != VK_SUCCESS || iface_ver < 4)) {
            safe_close_vk_lib(h, true);
            return nullptr;
        }

        auto enum_exts = reinterpret_cast<PFN_vkEnumerateInstanceExtensionProperties>(
            get(VK_NULL_HANDLE, "vkEnumerateInstanceExtensionProperties"));
        uint32_t ext_cnt = 0;
        if (!get(VK_NULL_HANDLE, "vkCreateInstance") || !enum_exts ||
            enum_exts(nullptr, &ext_cnt, nullptr) != VK_SUCCESS || ext_cnt == 0) {
            safe_close_vk_lib(h, true);
            return nullptr;
        }
        std::vector<VkExtensionProperties> exts(ext_cnt);
        if (enum_exts(nullptr, &ext_cnt, exts.data()) != VK_SUCCESS) {
            safe_close_vk_lib(h, true);
            return nullptr;
        }
        auto has_ext = [&](const char* name) {
            for (uint32_t i = 0; i < ext_cnt; ++i) {
                if (std::strcmp(exts[i].extensionName, name) == 0) return true;
            }
            return false;
        };
        if (!has_ext(VK_KHR_SURFACE_EXTENSION_NAME) || !has_ext("VK_KHR_android_surface")) {
            safe_close_vk_lib(h, true);
            return nullptr;
        }
        out_get = get;
        return h;
    }

    // 3-Tier Vulkan Loader (aligned with STORM DS):
    // Mali/PanVK env overrides + Tier 1: Direct ICD vk_icdGetInstanceProcAddr
    // -> Tier 2: libadrenotools adrenotools_open_libvulkan (ADRENOTOOLS_DRIVER_CUSTOM)
    // -> Tier 3: system libvulkan.so
    bool load_library(const std::string& custom_driver_path,
                      const std::string& native_lib_dir,
                      const std::string& tmp_dir) {
        safe_close_vk_lib(lib, using_custom_driver);
        getInstanceProcAddr = nullptr;
        getDeviceProcAddr = nullptr;
        enumerateInstanceExtensionProperties = nullptr;
        createInstance = nullptr;
        using_custom_driver = false;
        using_direct_icd = false;

        if (custom_driver_path.empty()) {
            // SAT-032: prevent PanVK/malisx2 overrides from leaking into system Vulkan driver
            unsetenv("PAN_I_WANT_A_BROKEN_VULKAN_DRIVER");
            unsetenv("PAN_MESA_DEBUG");
        }
        if (!custom_driver_path.empty()) {
            // ARM Mali PanVK / Panfrost / malisx2 Mesa overrides (Bifrost v7 / Valhall v9-v11 / 5th Gen v12-v13)
            if (contains_ci(custom_driver_path, "panvk") ||
                contains_ci(custom_driver_path, "panfrost") ||
                contains_ci(custom_driver_path, "malisx2") ||
                contains_ci(custom_driver_path, "mali")) {
                setenv("PAN_I_WANT_A_BROKEN_VULKAN_DRIVER", "1", 0);
                setenv("MESA_NO_ERROR", "1", 0);
                if (post_process_state().storm_compiler_enabled.load(std::memory_order_relaxed)) {
                    setenv("PAN_MESA_DEBUG", "gofaster", 0);
                }
            }

            // Tier 1: Direct ICD loader
            PFN_vkGetInstanceProcAddr icd_get = nullptr;
            lib = try_open_direct_icd(custom_driver_path, icd_get);
            if (lib && icd_get) {
                getInstanceProcAddr = icd_get;
                using_custom_driver = true;
                using_direct_icd = true;
                LOGI("Loaded custom Vulkan driver via Direct ICD: %s", custom_driver_path.c_str());
            }

#if defined(STORM_ENABLE_ADRENOTOOLS) && defined(__aarch64__)
            // Tier 2: libadrenotools custom Turnip / Adreno driver loader
            if (!lib && !native_lib_dir.empty()) {
                std::string drv_dir, drv_name;
                split_dir_and_file(custom_driver_path, drv_dir, drv_name);
                if (!drv_dir.empty() && !drv_name.empty()) {
                    const char* tmp_ptr = (android_get_device_api_level() < 29 && !tmp_dir.empty())
                        ? tmp_dir.c_str() : nullptr;
                    lib = adrenotools_open_libvulkan(
                        RTLD_NOW,
                        ADRENOTOOLS_DRIVER_CUSTOM,
                        tmp_ptr,
                        native_lib_dir.c_str(),
                        drv_dir.c_str(),
                        drv_name.c_str(),
                        nullptr,
                        nullptr);
                    if (lib) {
                        using_custom_driver = true;
                        LOGI("Loaded custom Vulkan driver via libadrenotools: %s", drv_name.c_str());
                    }
                }
            }
#else
            (void)native_lib_dir;
            (void)tmp_dir;
#endif
        }

        // Tier 3: System libvulkan.so fallback
        if (!lib) {
            lib = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
        }
        if (!lib) {
            LOGE("Failed to dlopen libvulkan.so");
            return false;
        }

        if (!getInstanceProcAddr) {
            getInstanceProcAddr = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib, "vkGetInstanceProcAddr"));
            if (!getInstanceProcAddr) {
                getInstanceProcAddr = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib, "vk_icdGetInstanceProcAddr"));
            }
        }
        if (!getInstanceProcAddr) {
            safe_close_vk_lib(lib, using_custom_driver);
            return false;
        }
        enumerateInstanceExtensionProperties = reinterpret_cast<PFN_vkEnumerateInstanceExtensionProperties>(
            getInstanceProcAddr(VK_NULL_HANDLE, "vkEnumerateInstanceExtensionProperties"));
        if (!enumerateInstanceExtensionProperties && !using_direct_icd && lib) {
            enumerateInstanceExtensionProperties = reinterpret_cast<PFN_vkEnumerateInstanceExtensionProperties>(
                dlsym(lib, "vkEnumerateInstanceExtensionProperties"));
        }
        createInstance = reinterpret_cast<PFN_vkCreateInstance>(getInstanceProcAddr(VK_NULL_HANDLE, "vkCreateInstance"));
        if (!createInstance && !using_direct_icd && lib) {
            createInstance = reinterpret_cast<PFN_vkCreateInstance>(dlsym(lib, "vkCreateInstance"));
        }
        if (!createInstance) {
            safe_close_vk_lib(lib, using_custom_driver);
            getInstanceProcAddr = nullptr;
            return false;
        }
        return true;
    }

    bool has_required_instance_extensions() const {
        if (!enumerateInstanceExtensionProperties) return true;
        uint32_t cnt = 0;
        if (enumerateInstanceExtensionProperties(nullptr, &cnt, nullptr) != VK_SUCCESS || cnt == 0) {
            return false;
        }
        std::vector<VkExtensionProperties> exts(cnt);
        if (enumerateInstanceExtensionProperties(nullptr, &cnt, exts.data()) != VK_SUCCESS) {
            return false;
        }
        auto has = [&](const char* name) {
            for (const auto& e : exts) {
                if (std::strcmp(e.extensionName, name) == 0) return true;
            }
            return false;
        };
        return has(VK_KHR_SURFACE_EXTENSION_NAME) && has("VK_KHR_android_surface");
    }

    uint32_t query_instance_version() const {
        if (!getInstanceProcAddr) return VK_API_VERSION_1_0;
        auto fn = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(
            getInstanceProcAddr(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
        uint32_t ver = VK_API_VERSION_1_0;
        if (fn && fn(&ver) == VK_SUCCESS && ver >= VK_API_VERSION_1_0) {
            return ver;
        }
        return VK_API_VERSION_1_0;
    }

    bool load_instance(VkInstance inst) {
        auto g = [&](auto& fn, const char* name) {
            auto p = reinterpret_cast<std::decay_t<decltype(fn)>>(getInstanceProcAddr(inst, name));
            if (!p && !using_direct_icd && lib) {
                p = reinterpret_cast<std::decay_t<decltype(fn)>>(dlsym(lib, name));
            }
            fn = p;
        };
        g(destroyInstance, "vkDestroyInstance");
        g(enumeratePhysicalDevices, "vkEnumeratePhysicalDevices");
        g(enumerateDeviceExtensionProperties, "vkEnumerateDeviceExtensionProperties");
        g(getPhysicalDeviceProperties, "vkGetPhysicalDeviceProperties");
        g(getPhysicalDeviceProperties2, "vkGetPhysicalDeviceProperties2");
        if (!getPhysicalDeviceProperties2) {
            g(getPhysicalDeviceProperties2, "vkGetPhysicalDeviceProperties2KHR");
        }
        g(getPhysicalDeviceMemoryProperties, "vkGetPhysicalDeviceMemoryProperties");
        g(getPhysicalDeviceFormatProperties, "vkGetPhysicalDeviceFormatProperties");
        g(getPhysicalDeviceQueueFamilyProperties, "vkGetPhysicalDeviceQueueFamilyProperties");
        g(createDevice, "vkCreateDevice");
        g(getDeviceProcAddr, "vkGetDeviceProcAddr");
        g(createAndroidSurfaceKHR, "vkCreateAndroidSurfaceKHR");
        g(destroySurfaceKHR, "vkDestroySurfaceKHR");
        g(getPhysicalDeviceSurfaceSupportKHR, "vkGetPhysicalDeviceSurfaceSupportKHR");
        g(getPhysicalDeviceSurfaceCapabilitiesKHR, "vkGetPhysicalDeviceSurfaceCapabilitiesKHR");
        g(getPhysicalDeviceSurfaceFormatsKHR, "vkGetPhysicalDeviceSurfaceFormatsKHR");
        g(getPhysicalDeviceSurfacePresentModesKHR, "vkGetPhysicalDeviceSurfacePresentModesKHR");
        return createDevice && createAndroidSurfaceKHR &&
               getPhysicalDeviceProperties && getPhysicalDeviceMemoryProperties &&
               getPhysicalDeviceQueueFamilyProperties && getPhysicalDeviceSurfaceCapabilitiesKHR;
    }

    bool load_device(VkInstance inst, VkDevice dev) {
        if (!dev) return false;
        auto d = [&](auto& fn, const char* name) {
            PFN_vkVoidFunction sym = nullptr;
            if (getDeviceProcAddr) {
                sym = getDeviceProcAddr(dev, name);
            }
            if (!sym && getInstanceProcAddr && inst) {
                sym = getInstanceProcAddr(inst, name);
            }
            if (!sym && !using_direct_icd && lib) {
                sym = reinterpret_cast<PFN_vkVoidFunction>(dlsym(lib, name));
            }
            fn = reinterpret_cast<std::decay_t<decltype(fn)>>(sym);
        };
        d(destroyDevice, "vkDestroyDevice");
        d(getDeviceQueue, "vkGetDeviceQueue");
        d(deviceWaitIdle, "vkDeviceWaitIdle");
        d(createSwapchainKHR, "vkCreateSwapchainKHR");
        d(destroySwapchainKHR, "vkDestroySwapchainKHR");
        d(getSwapchainImagesKHR, "vkGetSwapchainImagesKHR");
        d(acquireNextImageKHR, "vkAcquireNextImageKHR");
        d(queuePresentKHR, "vkQueuePresentKHR");
        d(createCommandPool, "vkCreateCommandPool");
        d(destroyCommandPool, "vkDestroyCommandPool");
        d(allocateCommandBuffers, "vkAllocateCommandBuffers");
        d(resetCommandBuffer, "vkResetCommandBuffer");
        d(beginCommandBuffer, "vkBeginCommandBuffer");
        d(endCommandBuffer, "vkEndCommandBuffer");
        d(queueSubmit, "vkQueueSubmit");
        d(createSemaphore, "vkCreateSemaphore");
        d(destroySemaphore, "vkDestroySemaphore");
        d(createFence, "vkCreateFence");
        d(destroyFence, "vkDestroyFence");
        d(waitForFences, "vkWaitForFences");
        d(resetFences, "vkResetFences");
        d(createBuffer, "vkCreateBuffer");
        d(destroyBuffer, "vkDestroyBuffer");
        d(getBufferMemoryRequirements, "vkGetBufferMemoryRequirements");
        d(bindBufferMemory, "vkBindBufferMemory");
        d(createImage, "vkCreateImage");
        d(destroyImage, "vkDestroyImage");
        d(getImageMemoryRequirements, "vkGetImageMemoryRequirements");
        d(bindImageMemory, "vkBindImageMemory");
        d(createImageView, "vkCreateImageView");
        d(destroyImageView, "vkDestroyImageView");
        d(createSampler, "vkCreateSampler");
        d(destroySampler, "vkDestroySampler");
        d(createRenderPass, "vkCreateRenderPass");
        d(destroyRenderPass, "vkDestroyRenderPass");
        d(createFramebuffer, "vkCreateFramebuffer");
        d(destroyFramebuffer, "vkDestroyFramebuffer");
        d(createDescriptorSetLayout, "vkCreateDescriptorSetLayout");
        d(destroyDescriptorSetLayout, "vkDestroyDescriptorSetLayout");
        d(createDescriptorPool, "vkCreateDescriptorPool");
        d(destroyDescriptorPool, "vkDestroyDescriptorPool");
        d(allocateDescriptorSets, "vkAllocateDescriptorSets");
        d(updateDescriptorSets, "vkUpdateDescriptorSets");
        d(createPipelineLayout, "vkCreatePipelineLayout");
        d(destroyPipelineLayout, "vkDestroyPipelineLayout");
        d(createPipelineCache, "vkCreatePipelineCache");
        d(destroyPipelineCache, "vkDestroyPipelineCache");
        d(getPipelineCacheData, "vkGetPipelineCacheData");
        d(createShaderModule, "vkCreateShaderModule");
        d(destroyShaderModule, "vkDestroyShaderModule");
        d(createGraphicsPipelines, "vkCreateGraphicsPipelines");
        d(destroyPipeline, "vkDestroyPipeline");
        d(allocateMemory, "vkAllocateMemory");
        d(freeMemory, "vkFreeMemory");
        d(mapMemory, "vkMapMemory");
        d(unmapMemory, "vkUnmapMemory");
        d(cmdPipelineBarrier, "vkCmdPipelineBarrier");
        d(cmdCopyBufferToImage, "vkCmdCopyBufferToImage");
        d(cmdCopyImage, "vkCmdCopyImage");
        d(cmdBlitImage, "vkCmdBlitImage");
        d(cmdClearColorImage, "vkCmdClearColorImage");
        d(cmdBeginRenderPass, "vkCmdBeginRenderPass");
        d(cmdEndRenderPass, "vkCmdEndRenderPass");
        d(cmdBindPipeline, "vkCmdBindPipeline");
        d(cmdBindDescriptorSets, "vkCmdBindDescriptorSets");
        d(cmdSetViewport, "vkCmdSetViewport");
        d(cmdSetScissor, "vkCmdSetScissor");
        d(cmdPushConstants, "vkCmdPushConstants");
        d(cmdDraw, "vkCmdDraw");
        return destroyDevice && getDeviceQueue && deviceWaitIdle &&
               createSwapchainKHR && acquireNextImageKHR && queuePresentKHR &&
               createCommandPool && allocateCommandBuffers && queueSubmit &&
               createFence && resetFences && waitForFences &&
               createRenderPass && createFramebuffer && createImageView &&
               createSampler && createShaderModule && createGraphicsPipelines &&
               createPipelineLayout && createDescriptorSetLayout && createDescriptorPool &&
               allocateDescriptorSets && updateDescriptorSets &&
               cmdBeginRenderPass && cmdEndRenderPass && cmdBindPipeline &&
               cmdBindDescriptorSets && cmdSetViewport && cmdSetScissor &&
               cmdPushConstants && cmdDraw;
    }
};

struct OffscreenTarget {
    VkImage image = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    VkImageView view = VK_NULL_HANDLE;
    VkFramebuffer framebuffer = VK_NULL_HANDLE;
    VkImageLayout layout = VK_IMAGE_LAYOUT_UNDEFINED;
    uint32_t width = 0;
    uint32_t height = 0;
};

class VulkanRenderer {
public:
    bool configure_driver(int mode, const std::string& driver_path,
                          const std::string& hook_dir, const std::string& tmp_dir) {
        std::lock_guard<std::mutex> lock(mu_);
        cfg_mode_ = mode;
        cfg_driver_path_ = (mode == 1) ? driver_path : std::string();
        cfg_hook_dir_ = hook_dir;
        cfg_tmp_dir_ = tmp_dir;
        probed_once_ = false;
        probe_ok_ = false;
        return true;
    }

    void set_pipeline_cache_file(const std::string& path) {
        std::lock_guard<std::mutex> lock(mu_);
        pipeline_cache_path_ = path;
    }

    bool probe_full_info(uint32_t& out_vendor_id,
                         std::string& out_device_name,
                         std::string& out_device_api_ver,
                         std::string& out_instance_api_ver,
                         std::string& out_driver_info) {
        std::lock_guard<std::mutex> lock(mu_);
        if (probed_once_) {
            out_vendor_id = vendor_id_;
            out_device_name = device_name_;
            out_device_api_ver = device_api_ver_;
            out_instance_api_ver = instance_api_ver_;
            out_driver_info = driver_info_;
            return probe_ok_;
        }
        probed_once_ = true;
        probe_ok_ = false;
        VkFuncs tmp{};
        const std::string probe_drv = (cfg_mode_ == 1) ? cfg_driver_path_ : std::string();
        if (!tmp.load_library(probe_drv, cfg_hook_dir_, cfg_tmp_dir_)) return false;
        if (!tmp.has_required_instance_extensions()) {
            safe_close_vk_lib(tmp.lib, tmp.using_custom_driver);
            return false;
        }
        uint32_t inst_ver = tmp.query_instance_version();
        uint32_t req_api = (inst_ver >= VK_API_VERSION_1_1) ? VK_API_VERSION_1_1 : VK_API_VERSION_1_0;

        VkApplicationInfo app{};
        app.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
        app.pApplicationName = "STORM SATURN";
        app.apiVersion = req_api;
        const char* exts[] = { "VK_KHR_surface", "VK_KHR_android_surface" };
        VkInstanceCreateInfo ci{};
        ci.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
        ci.pApplicationInfo = &app;
        ci.enabledExtensionCount = 2;
        ci.ppEnabledExtensionNames = exts;
        VkInstance inst = VK_NULL_HANDLE;
        VkResult cres = tmp.createInstance(&ci, nullptr, &inst);
        if (cres != VK_SUCCESS) {
            app.apiVersion = VK_API_VERSION_1_0;
            inst_ver = VK_API_VERSION_1_0;
            cres = tmp.createInstance(&ci, nullptr, &inst);
        }
        std::string inst_ver_str = format_vk_version(inst_ver);
        if (cres != VK_SUCCESS) {
            safe_close_vk_lib(tmp.lib, tmp.using_custom_driver);
            return false;
        }
        uint32_t count = 0;
        bool ok = false;
        if (tmp.load_instance(inst) && tmp.enumeratePhysicalDevices && tmp.getPhysicalDeviceProperties &&
            tmp.enumeratePhysicalDevices(inst, &count, nullptr) == VK_SUCCESS && count > 0) {
            std::vector<VkPhysicalDevice> devs(count);
            if (tmp.enumeratePhysicalDevices(inst, &count, devs.data()) == VK_SUCCESS && count > 0) {
                VkPhysicalDevice best_dev = devs[0];
                VkPhysicalDeviceProperties best_props{};
                tmp.getPhysicalDeviceProperties(best_dev, &best_props);
                auto has_gfx_queue = [&](VkPhysicalDevice dev) -> bool {
                    if (!tmp.getPhysicalDeviceQueueFamilyProperties) return true;
                    uint32_t qfc = 0;
                    tmp.getPhysicalDeviceQueueFamilyProperties(dev, &qfc, nullptr);
                    if (qfc == 0) return false;
                    std::vector<VkQueueFamilyProperties> qfs(qfc);
                    tmp.getPhysicalDeviceQueueFamilyProperties(dev, &qfc, qfs.data());
                    for (uint32_t q = 0; q < qfc; ++q) {
                        if (qfs[q].queueFlags & VK_QUEUE_GRAPHICS_BIT) return true;
                    }
                    return false;
                };
                bool best_has_gfx = has_gfx_queue(best_dev);
                for (uint32_t i = 0; i < count; ++i) {
                    VkPhysicalDeviceProperties cand{};
                    tmp.getPhysicalDeviceProperties(devs[i], &cand);
                    if (!has_gfx_queue(devs[i])) continue;
                    if (!best_has_gfx ||
                        cand.deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU ||
                        cand.deviceType == VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU) {
                        best_dev = devs[i];
                        best_props = cand;
                        best_has_gfx = true;
                        if (cand.deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU ||
                            cand.deviceType == VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU) {
                            break;
                        }
                    }
                    if (best_props.deviceType == VK_PHYSICAL_DEVICE_TYPE_CPU &&
                        cand.deviceType != VK_PHYSICAL_DEVICE_TYPE_CPU) {
                        best_dev = devs[i];
                        best_props = cand;
                        best_has_gfx = true;
                    }
                }

                std::string drv_str;
                if (tmp.getPhysicalDeviceProperties2 && best_props.apiVersion >= VK_API_VERSION_1_1) {
                    VkPhysicalDeviceDriverProperties drv_props{};
                    drv_props.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES;
                    VkPhysicalDeviceProperties2 props2{};
                    props2.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2;
                    props2.pNext = &drv_props;
                    tmp.getPhysicalDeviceProperties2(best_dev, &props2);
                    std::string dname(drv_props.driverName);
                    std::string dinfo(drv_props.driverInfo);
                    if (!dname.empty() && !dinfo.empty()) drv_str = dname + " " + dinfo;
                    else if (!dname.empty()) drv_str = dname;
                    else if (!dinfo.empty()) drv_str = dinfo;
                }
                if (drv_str.empty()) {
                    char vbuf[64];
                    std::snprintf(vbuf, sizeof(vbuf), "driverVersion 0x%X", best_props.driverVersion);
                    drv_str = vbuf;
                }

                vendor_id_ = best_props.vendorID;
                device_name_ = best_props.deviceName;
                device_api_ver_ = format_vk_version(best_props.apiVersion);
                instance_api_ver_ = inst_ver_str;
                driver_info_ = drv_str;

                out_vendor_id = vendor_id_;
                out_device_name = device_name_;
                out_device_api_ver = device_api_ver_;
                out_instance_api_ver = instance_api_ver_;
                out_driver_info = driver_info_;
                ok = true;
            }
        }
        if (tmp.destroyInstance) tmp.destroyInstance(inst, nullptr);
        safe_close_vk_lib(tmp.lib, tmp.using_custom_driver);
        probe_ok_ = ok;
        return ok;
    }

    bool probe_info(std::string& out_device_name, std::string& out_device_api_ver, std::string& out_instance_api_ver) {
        uint32_t vid = 0;
        std::string drv;
        return probe_full_info(vid, out_device_name, out_device_api_ver, out_instance_api_ver, drv);
    }

    bool init(ANativeWindow* window, const std::string& custom_driver_path,
              const std::string& native_lib_dir, const std::string& tmp_dir) {
        std::lock_guard<std::mutex> lock(mu_);
        destroy_locked();
        if (!window) return false;
        window_ = window;
        ANativeWindow_acquire(window_);

        const std::string eff_drv = !custom_driver_path.empty()
            ? custom_driver_path
            : ((cfg_mode_ == 1) ? cfg_driver_path_ : std::string());
        const std::string eff_lib = !native_lib_dir.empty() ? native_lib_dir : cfg_hook_dir_;
        const std::string eff_tmp = !tmp_dir.empty() ? tmp_dir : cfg_tmp_dir_;

        if (!vk_.load_library(eff_drv, eff_lib, eff_tmp)) {
            destroy_locked();
            return false;
        }
        if (!vk_.has_required_instance_extensions()) {
            LOGE("Vulkan instance missing VK_KHR_surface or VK_KHR_android_surface");
            destroy_locked();
            return false;
        }

        uint32_t inst_ver = vk_.query_instance_version();
        uint32_t req_api = (inst_ver >= VK_API_VERSION_1_1) ? VK_API_VERSION_1_1 : VK_API_VERSION_1_0;

        VkApplicationInfo app{};
        app.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
        app.pApplicationName = "STORM SATURN";
        app.applicationVersion = VK_MAKE_VERSION(2, 0, 0);
        app.pEngineName = "STORM SATURN Core";
        app.apiVersion = req_api;

        const char* inst_exts[] = { "VK_KHR_surface", "VK_KHR_android_surface" };
        VkInstanceCreateInfo ici{};
        ici.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
        ici.pApplicationInfo = &app;
        ici.enabledExtensionCount = 2;
        ici.ppEnabledExtensionNames = inst_exts;

        VkResult cres = vk_.createInstance(&ici, nullptr, &instance_);
        if (cres != VK_SUCCESS) {
            app.apiVersion = VK_API_VERSION_1_0;
            inst_ver = VK_API_VERSION_1_0;
            cres = vk_.createInstance(&ici, nullptr, &instance_);
        }
        instance_api_ver_ = format_vk_version(inst_ver);
        if (cres != VK_SUCCESS) {
            destroy_locked();
            return false;
        }
        if (!vk_.load_instance(instance_)) {
            destroy_locked();
            return false;
        }

        VkAndroidSurfaceCreateInfoKHR sci{};
        sci.sType = VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR;
        sci.window = window_;
        if (vk_.createAndroidSurfaceKHR(instance_, &sci, nullptr, &surface_) != VK_SUCCESS) {
            destroy_locked();
            return false;
        }

        uint32_t dev_count = 0;
        vk_.enumeratePhysicalDevices(instance_, &dev_count, nullptr);
        if (dev_count == 0) {
            destroy_locked();
            return false;
        }
        std::vector<VkPhysicalDevice> devs(dev_count);
        vk_.enumeratePhysicalDevices(instance_, &dev_count, devs.data());

        struct DeviceCandidate {
            VkPhysicalDevice phys = VK_NULL_HANDLE;
            uint32_t qf = UINT32_MAX;
            VkPhysicalDeviceProperties props{};
            int score = 0;
        };
        std::vector<DeviceCandidate> candidates;
        candidates.reserve(dev_count);

        for (uint32_t d = 0; d < dev_count; ++d) {
            VkPhysicalDevice cand = devs[d];
            VkPhysicalDeviceProperties cprops{};
            vk_.getPhysicalDeviceProperties(cand, &cprops);

            if (vk_.enumerateDeviceExtensionProperties) {
                uint32_t dext_cnt = 0;
                if (vk_.enumerateDeviceExtensionProperties(cand, nullptr, &dext_cnt, nullptr) != VK_SUCCESS || dext_cnt == 0) {
                    continue;
                }
                std::vector<VkExtensionProperties> dexts(dext_cnt);
                if (vk_.enumerateDeviceExtensionProperties(cand, nullptr, &dext_cnt, dexts.data()) != VK_SUCCESS) {
                    continue;
                }
                bool has_swapchain = false;
                for (const auto& e : dexts) {
                    if (std::strcmp(e.extensionName, VK_KHR_SWAPCHAIN_EXTENSION_NAME) == 0) {
                        has_swapchain = true;
                        break;
                    }
                }
                if (!has_swapchain) continue;
            }

            uint32_t qf_count = 0;
            vk_.getPhysicalDeviceQueueFamilyProperties(cand, &qf_count, nullptr);
            if (qf_count == 0) continue;
            std::vector<VkQueueFamilyProperties> qfs(qf_count);
            vk_.getPhysicalDeviceQueueFamilyProperties(cand, &qf_count, qfs.data());

            uint32_t found_qf = UINT32_MAX;
            uint32_t first_gfx_qf = UINT32_MAX;
            for (uint32_t i = 0; i < qf_count; ++i) {
                if (qfs[i].queueFlags & VK_QUEUE_GRAPHICS_BIT) {
                    if (first_gfx_qf == UINT32_MAX) first_gfx_qf = i;
                    VkBool32 present_ok = VK_FALSE;
                    if (!vk_.getPhysicalDeviceSurfaceSupportKHR ||
                        (vk_.getPhysicalDeviceSurfaceSupportKHR(cand, i, surface_, &present_ok) == VK_SUCCESS && present_ok)) {
                        found_qf = i;
                        break;
                    }
                }
            }
            if (found_qf == UINT32_MAX) found_qf = first_gfx_qf;
            if (found_qf == UINT32_MAX) continue;

            VkSurfaceCapabilitiesKHR scaps{};
            if (vk_.getPhysicalDeviceSurfaceCapabilitiesKHR(cand, surface_, &scaps) != VK_SUCCESS) continue;
            if ((scaps.supportedUsageFlags & VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT) == 0) {
                LOGW("Skipping GPU %s: surface lacks VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT", cprops.deviceName);
                continue;
            }

            int score = 0;
            if (cprops.deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU) score += 100;
            else if (cprops.deviceType == VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU) score += 80;
            else if (cprops.deviceType != VK_PHYSICAL_DEVICE_TYPE_CPU) score += 40;
            candidates.push_back({ cand, found_qf, cprops, score });
        }

        std::stable_sort(candidates.begin(), candidates.end(),
                         [](const DeviceCandidate& a, const DeviceCandidate& b) { return a.score > b.score; });

        phys_ = VK_NULL_HANDLE;
        queue_family_ = UINT32_MAX;
        VkPhysicalDeviceProperties props{};
        const char* dev_exts[] = { "VK_KHR_swapchain" };
        for (const auto& cand : candidates) {
            float prio = 1.0f;
            VkDeviceQueueCreateInfo qci{};
            qci.sType = VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO;
            qci.queueFamilyIndex = cand.qf;
            qci.queueCount = 1;
            qci.pQueuePriorities = &prio;

            VkDeviceCreateInfo dci{};
            dci.sType = VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO;
            dci.queueCreateInfoCount = 1;
            dci.pQueueCreateInfos = &qci;
            dci.enabledExtensionCount = 1;
            dci.ppEnabledExtensionNames = dev_exts;

            VkDevice trial_dev = VK_NULL_HANDLE;
            if (vk_.createDevice(cand.phys, &dci, nullptr, &trial_dev) != VK_SUCCESS || !trial_dev) {
                LOGW("vkCreateDevice failed on %s, trying next physical device", cand.props.deviceName);
                continue;
            }
            if (!vk_.load_device(instance_, trial_dev)) {
                LOGW("Failed to resolve device entry points on %s, trying next physical device", cand.props.deviceName);
                if (vk_.destroyDevice) vk_.destroyDevice(trial_dev, nullptr);
                continue;
            }
            phys_ = cand.phys;
            queue_family_ = cand.qf;
            props = cand.props;
            device_ = trial_dev;
            break;
        }
        if (phys_ == VK_NULL_HANDLE || device_ == VK_NULL_HANDLE || queue_family_ == UINT32_MAX) {
            destroy_locked();
            return false;
        }

        vendor_id_ = props.vendorID;
        device_name_ = props.deviceName;
        device_api_ver_ = format_vk_version(props.apiVersion);
        vk_.getPhysicalDeviceMemoryProperties(phys_, &mem_props_);
        vk_.getDeviceQueue(device_, queue_family_, 0, &queue_);

        VkCommandPoolCreateInfo cpci{};
        cpci.sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
        cpci.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        cpci.queueFamilyIndex = queue_family_;
        if (vk_.createCommandPool(device_, &cpci, nullptr, &cmd_pool_) != VK_SUCCESS) {
            destroy_locked();
            return false;
        }

        VkCommandBufferAllocateInfo cbai{};
        cbai.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
        cbai.commandPool = cmd_pool_;
        cbai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        cbai.commandBufferCount = kMaxFramesInFlight;
        if (vk_.allocateCommandBuffers(device_, &cbai, cmd_buf_) != VK_SUCCESS) {
            destroy_locked();
            return false;
        }

        VkSemaphoreCreateInfo sem_ci{ VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, nullptr, 0 };
        VkFenceCreateInfo fence_ci{ VK_STRUCTURE_TYPE_FENCE_CREATE_INFO, nullptr, VK_FENCE_CREATE_SIGNALED_BIT };
        for (int f = 0; f < kMaxFramesInFlight; ++f) {
            if (vk_.createSemaphore(device_, &sem_ci, nullptr, &img_avail_sem_[f]) != VK_SUCCESS ||
                vk_.createFence(device_, &fence_ci, nullptr, &in_flight_fence_[f]) != VK_SUCCESS) {
                destroy_locked();
                return false;
            }
        }
        cur_frame_ = 0;

        init_pipeline_cache_locked();
        init_gpu_postprocess_locked();

        if (!recreate_swapchain_locked()) {
            destroy_locked();
            return false;
        }
        consecutive_timeouts_ = 0;
        consecutive_recreate_fails_ = 0;
        probed_once_ = true;
        probe_ok_ = true;
        ready_ = true;
        LOGI("Vulkan %s (instance %s) initialized on %s (%ux%u, custom=%d, gpu_spv=%d)",
             device_api_ver_.c_str(), instance_api_ver_.c_str(),
             device_name_.c_str(), swap_extent_.width, swap_extent_.height,
             vk_.using_custom_driver ? 1 : 0, pp_gpu_ready_ ? 1 : 0);
        return true;
    }

    void resize(int w, int h) {
        std::lock_guard<std::mutex> lock(mu_);
        if (!ready_ || w <= 0 || h <= 0) return;
        if (w != surface_w_ || h != surface_h_) {
            need_recreate_ = true;
        }
    }

    bool render(const uint32_t* rgba, int w, int h,
                int vp_x, int vp_y, int vp_w, int vp_h,
                bool linear_filter) {
        std::lock_guard<std::mutex> lock(mu_);
        if (!ready_) return false;
        if (!rgba || w <= 0 || h <= 0 || vp_w <= 0 || vp_h <= 0) return true;

        if (window_) {
            const int cur_win_w = ANativeWindow_getWidth(window_);
            const int cur_win_h = ANativeWindow_getHeight(window_);
            if (cur_win_w > 0 && cur_win_h > 0 &&
                (static_cast<uint32_t>(cur_win_w) != swap_extent_.width ||
                 static_cast<uint32_t>(cur_win_h) != swap_extent_.height)) {
                need_recreate_ = true;
            }
        }
        const bool ff_active = (pp_get_fast_forward() > 1.05f);
        if (ff_active != swapchain_ff_active_ && !mailbox_supported_ && immediate_supported_) {
            need_recreate_ = true;
        }
        if (need_recreate_) {
            if (!recreate_swapchain_locked()) {
                ++consecutive_recreate_fails_;
                LOGE("Vulkan swapchain recreate failed (%d/3)", consecutive_recreate_fails_);
                if (consecutive_recreate_fails_ >= 3) {
                    ready_ = false;
                }
                return false;
            }
            consecutive_recreate_fails_ = 0;
            need_recreate_ = false;
        }

        const int sw = static_cast<int>(swap_extent_.width);
        const int sh = static_cast<int>(swap_extent_.height);
        if (sw <= 0 || sh <= 0 || vp_w <= 0 || vp_h <= 0 || swapchain_ == VK_NULL_HANDLE) return true;

        const int fi = cur_frame_;
        VkFence& fence = in_flight_fence_[fi];
        VkSemaphore avail_sem = img_avail_sem_[fi];
        VkCommandBuffer cmd = cmd_buf_[fi];

        if (fence == VK_NULL_HANDLE) {
            need_recreate_ = true;
            return true;
        }
        VkResult wf = vk_.waitForFences(device_, 1, &fence, VK_TRUE, 250000000ULL);
        if (wf == VK_TIMEOUT) {
            if (++consecutive_timeouts_ >= 5) {
                need_recreate_ = true;
                consecutive_timeouts_ = 0;
            }
            return true;
        }
        if (wf != VK_SUCCESS) {
            if (wf == VK_ERROR_DEVICE_LOST) {
                ready_ = false;
                return false;
            }
            need_recreate_ = true;
            return true;
        }

        const PostProcessParams post = get_post_process_params();
        const bool can_gpu_pp = pp_gpu_ready_;
        const bool fg_midpoint = can_gpu_pp && !ff_active &&
                                 post.frame_gen_enabled &&
                                 post.frame_gen_alpha > 0.01f &&
                                 post.frame_gen_alpha < 0.99f;
        const bool want_fsr = can_gpu_pp && !ff_active && !librashader_has_preset() &&
                              (post.fsr_mode >= 1 && post.fsr_mode <= 5);
        const bool want_3d = can_gpu_pp && !ff_active &&
                             post.depth_3d_mode > 0 && post.depth_3d_factor > 0.01f;

        // SAT-030: Safely fit viewport inside swap_extent_ even during transient orientation frames
        int safe_x = vp_x;
        int safe_y = vp_y;
        int safe_w = vp_w;
        int safe_h = vp_h;
        if (safe_w > sw || safe_h > sh) {
            const float fit = std::min(static_cast<float>(sw) / static_cast<float>(std::max(1, safe_w)),
                                       static_cast<float>(sh) / static_cast<float>(std::max(1, safe_h)));
            safe_w = std::max(1, static_cast<int>(std::lround(static_cast<float>(safe_w) * fit)));
            safe_h = std::max(1, static_cast<int>(std::lround(static_cast<float>(safe_h) * fit)));
            safe_x = (sw - safe_w) / 2;
            safe_y = (sh - safe_h) / 2;
        }
        int dx0 = std::clamp(safe_x, 0, sw - 1);
        int dx1 = std::clamp(safe_x + safe_w, dx0 + 1, sw);
        int dy0 = std::clamp(safe_y, 0, sh - 1);
        int dy1 = std::clamp(safe_y + safe_h, dy0 + 1, sh);
        if (dx1 <= dx0 || dy1 <= dy0 || swap_extent_.width == 0 || swap_extent_.height == 0) return true;
        uint32_t dst_w = static_cast<uint32_t>(dx1 - dx0);
        uint32_t dst_h = static_cast<uint32_t>(dy1 - dy0);

        if (!ensure_source_image_locked(fi, static_cast<uint32_t>(w), static_cast<uint32_t>(h))) return true;
        if (can_gpu_pp && (fg_midpoint || (want_fsr && post.fsr_mode >= 2))) {
            ensure_offscreen_target_locked(pp_prev_, static_cast<uint32_t>(w), static_cast<uint32_t>(h));
        }
        const bool want_librashader = !want_fsr && librashader_has_preset() &&
                                      ensure_shader_out_image_locked(dst_w, dst_h);

        uint32_t img_idx = 0;
        VkResult acq = vk_.acquireNextImageKHR(device_, swapchain_, 250000000ULL, avail_sem, VK_NULL_HANDLE, &img_idx);
        if (acq == VK_TIMEOUT) {
            if (++consecutive_timeouts_ >= 5) {
                need_recreate_ = true;
                consecutive_timeouts_ = 0;
            }
            return true;
        }
        if (acq == VK_ERROR_OUT_OF_DATE_KHR) {
            need_recreate_ = true;
            return true;
        }
        if (acq != VK_SUCCESS && acq != VK_SUBOPTIMAL_KHR) {
            if (acq == VK_ERROR_DEVICE_LOST) {
                ready_ = false;
                return false;
            }
            need_recreate_ = true;
            return true;
        }
        if (img_idx >= swap_images_.size() || img_idx >= render_done_sems_.size()) {
            recreate_frame_img_avail_locked(fi);
            need_recreate_ = true;
            return true;
        }

        const size_t bytes = static_cast<size_t>(w) * static_cast<size_t>(h) * 4;
        if (mapped_ptr_[fi]) {
            std::memcpy(mapped_ptr_[fi], rgba, bytes);
        }

        vk_.resetCommandBuffer(cmd, 0);
        VkCommandBufferBeginInfo bi{ VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO, nullptr, VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT, nullptr };
        vk_.beginCommandBuffer(cmd, &bi);

        VkImage swap_img = swap_images_[img_idx];
        VkImage cur_src_img = src_img_[fi];
        VkImageView cur_src_view = src_view_[fi];

        transition_image(cmd, cur_src_img, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                         0, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);

        VkBufferImageCopy region{};
        region.imageSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 };
        region.imageExtent = { static_cast<uint32_t>(w), static_cast<uint32_t>(h), 1 };
        vk_.cmdCopyBufferToImage(cmd, staging_buf_[fi], cur_src_img, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region);

        const uint64_t cur_seq = pp_get_frame_seq();
        if (pp_prev_.width != static_cast<uint32_t>(w) || pp_prev_.height != static_cast<uint32_t>(h)) {
            pp_prev_valid_ = false;
            fsr3_history_valid_ = false;
        }

        VkImage active_img = cur_src_img;
        VkImageView active_view = cur_src_view;
        uint32_t active_w = static_cast<uint32_t>(w);
        uint32_t active_h = static_cast<uint32_t>(h);
        VkImageLayout active_layout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        VkImageLayout cur_src_layout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;

        auto ensure_active_shader_read = [&]() {
            if (active_layout != VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL) {
                transition_image(cmd, active_img, active_layout, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                                 VK_ACCESS_TRANSFER_WRITE_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT,
                                 VK_ACCESS_SHADER_READ_BIT,
                                 VK_PIPELINE_STAGE_TRANSFER_BIT | VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
                                 VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
                active_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                if (active_img == cur_src_img) {
                    cur_src_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                }
            }
        };

        if (fg_midpoint && pp_prev_.image && pp_prev_valid_ &&
            ensure_offscreen_target_locked(pp_fg_, static_cast<uint32_t>(w), static_cast<uint32_t>(h))) {
            ensure_active_shader_read();
            if (pp_prev_.layout != VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL) {
                transition_image(cmd, pp_prev_.image, pp_prev_.layout, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                                 VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT,
                                 VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
                pp_prev_.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
            }
            VkPushConstants pc{};
            pc.p0[0] = 1.0f / static_cast<float>(w);
            pc.p0[1] = 1.0f / static_cast<float>(h);
            pc.p0[2] = post.frame_gen_alpha;
            run_triple_pass(cmd, pipe_fg_, ds_fg_[fi], pp_fg_,
                            pp_prev_.view, active_view, active_view, linear_sampler_, pc);
            active_img = pp_fg_.image;
            active_view = pp_fg_.view;
            active_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        }

        bool native_fsr_used = false;
        if (want_fsr) {
            float q_scale = fsr_quality_scale(post.fsr_quality);
            uint32_t st_w = static_cast<uint32_t>(std::max(1, std::clamp(static_cast<int>(std::lround(static_cast<float>(dst_w) * q_scale)),
                                                                          std::min(static_cast<int>(active_w), static_cast<int>(dst_w)),
                                                                          std::max(static_cast<int>(active_w), static_cast<int>(dst_w)))));
            uint32_t st_h = static_cast<uint32_t>(std::max(1, std::clamp(static_cast<int>(std::lround(static_cast<float>(dst_h) * q_scale)),
                                                                          std::min(static_cast<int>(active_h), static_cast<int>(dst_h)),
                                                                          std::max(static_cast<int>(active_h), static_cast<int>(dst_h)))));
            float sharp = std::clamp(post.rcas_sharpness + fsr_quality_sharpness_bias(post.fsr_quality), 0.0f, 1.0f);

            if (post.fsr_mode == 1 &&
                ensure_offscreen_target_locked(pp_stage_, st_w, st_h) &&
                ensure_offscreen_target_locked(pp_rcas_, dst_w, dst_h)) {
                ensure_active_shader_read();
                VkPushConstants pc_easu{};
                pc_easu.p0[0] = static_cast<float>(active_w);
                pc_easu.p0[1] = static_cast<float>(active_h);
                pc_easu.p0[2] = 1.0f / static_cast<float>(active_w);
                pc_easu.p0[3] = 1.0f / static_cast<float>(active_h);
                run_single_pass(cmd, pipe_easu_, ds_easu_[fi], pp_stage_, active_view, linear_sampler_, pc_easu);

                VkPushConstants pc_rcas{};
                pc_rcas.p0[0] = 1.0f / static_cast<float>(st_w);
                pc_rcas.p0[1] = 1.0f / static_cast<float>(st_h);
                pc_rcas.p0[2] = sharp;
                run_single_pass(cmd, pipe_rcas_, ds_rcas_[fi], pp_rcas_, pp_stage_.view, linear_sampler_, pc_rcas);

                active_img = pp_rcas_.image;
                active_view = pp_rcas_.view;
                active_w = dst_w;
                active_h = dst_h;
                active_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                native_fsr_used = true;
            } else if (post.fsr_mode >= 2 &&
                       ensure_offscreen_target_locked(pp_stage_, st_w, st_h) &&
                       ensure_offscreen_target_locked(pp_history_, st_w, st_h) &&
                       ensure_offscreen_target_locked(pp_rcas_, dst_w, dst_h)) {
                ensure_active_shader_read();
                if (pp_prev_.image && pp_prev_.layout != VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL) {
                    transition_image(cmd, pp_prev_.image, pp_prev_.layout, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                                     VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT,
                                     VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
                    pp_prev_.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                }
                if (pp_history_.layout != VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL) {
                    transition_image(cmd, pp_history_.image, pp_history_.layout, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                                     VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT,
                                     VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
                    pp_history_.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                }
                float jx = (halton_seq((fsr3_frame_idx_ & 15) + 1, 2) - 0.5f) * 0.5f;
                float jy = (halton_seq((fsr3_frame_idx_ & 15) + 1, 3) - 0.5f) * 0.5f;
                VkPushConstants pc_temp{};
                pc_temp.p0[0] = static_cast<float>(active_w);
                pc_temp.p0[1] = static_cast<float>(active_h);
                pc_temp.p0[2] = 1.0f / static_cast<float>(active_w);
                pc_temp.p0[3] = 1.0f / static_cast<float>(active_h);
                pc_temp.p1[0] = jx;
                pc_temp.p1[1] = jy;
                pc_temp.p1[2] = (fsr3_history_valid_ && pp_history_.width == st_w && pp_history_.height == st_h) ? 0.0f : 1.0f;

                VkImageView prev_v = (pp_prev_.view && pp_prev_valid_) ? pp_prev_.view : active_view;
                VkImageView hist_v = fsr3_history_valid_ ? pp_history_.view : active_view;
                run_triple_pass(cmd, pipe_temporal_, ds_temporal_[fi], pp_stage_, active_view, prev_v, hist_v, linear_sampler_, pc_temp);

                // Copy pp_stage_ -> pp_history_
                transition_image(cmd, pp_stage_.image, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                                 VK_ACCESS_SHADER_READ_BIT, VK_ACCESS_TRANSFER_READ_BIT,
                                 VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
                transition_image(cmd, pp_history_.image, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                                 VK_ACCESS_SHADER_READ_BIT, VK_ACCESS_TRANSFER_WRITE_BIT,
                                 VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
                VkImageCopy ic{};
                ic.srcSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 };
                ic.dstSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 };
                ic.extent = { st_w, st_h, 1 };
                vk_.cmdCopyImage(cmd, pp_stage_.image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                                 pp_history_.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &ic);
                transition_image(cmd, pp_stage_.image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                                 VK_ACCESS_TRANSFER_READ_BIT, VK_ACCESS_SHADER_READ_BIT,
                                 VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
                transition_image(cmd, pp_history_.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                                 VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT,
                                 VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
                pp_history_.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                fsr3_history_valid_ = true;
                fsr3_frame_idx_ = (fsr3_frame_idx_ + 1) & 15;

                VkPushConstants pc_rcas{};
                pc_rcas.p0[0] = 1.0f / static_cast<float>(st_w);
                pc_rcas.p0[1] = 1.0f / static_cast<float>(st_h);
                pc_rcas.p0[2] = sharp;
                run_single_pass(cmd, pipe_rcas_, ds_rcas_[fi], pp_rcas_, pp_stage_.view, linear_sampler_, pc_rcas);

                active_img = pp_rcas_.image;
                active_view = pp_rcas_.view;
                active_w = dst_w;
                active_h = dst_h;
                active_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
                native_fsr_used = true;
            }
        }

        if (want_3d && ensure_offscreen_target_locked(pp_3d_, dst_w, dst_h)) {
            ensure_active_shader_read();
            VkPushConstants pc_3d{};
            pc_3d.p0[0] = 1.0f / static_cast<float>(active_w);
            pc_3d.p0[1] = 1.0f / static_cast<float>(active_h);
            pc_3d.p0[2] = static_cast<float>(post.depth_3d_mode);
            pc_3d.p0[3] = post.depth_3d_factor;
            pc_3d.p1[0] = post.gyro_tilt_x * post.gyro_3d_sensitivity;
            pc_3d.p1[1] = post.gyro_tilt_y * post.gyro_3d_sensitivity;
            pc_3d.p1[2] = post.depth_3d_convergence;
            run_single_pass(cmd, pipe_3d_, ds_3d_[fi], pp_3d_, active_view, linear_sampler_, pc_3d);

            active_img = pp_3d_.image;
            active_view = pp_3d_.view;
            active_w = dst_w;
            active_h = dst_h;
            active_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        }

        bool shaded = false;
        if (want_librashader) {
            ensure_active_shader_read();
            transition_image(cmd, shader_out_img_, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
                             0, VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT,
                             VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT);

            shaded = librashader_apply_vk(
                instance_, phys_, device_, queue_, vk_.getInstanceProcAddr, cmd,
                active_img, VK_FORMAT_R8G8B8A8_UNORM, active_w, active_h,
                shader_out_img_, VK_FORMAT_R8G8B8A8_UNORM, dst_w, dst_h,
                static_cast<uint32_t>(swap_images_.size()), 0);
        }

        VkImageView present_view = active_view;
        uint32_t present_w = active_w;
        uint32_t present_h = active_h;
        bool use_linear = linear_filter || native_fsr_used;

        if (shaded && shader_out_view_ != VK_NULL_HANDLE) {
            transition_image(cmd, shader_out_img_, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                             VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT,
                             VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
            present_view = shader_out_view_;
            present_w = dst_w;
            present_h = dst_h;
            use_linear = true;
        } else {
            ensure_active_shader_read();
            present_view = active_view;
            present_w = active_w;
            present_h = active_h;
        }

        // Unconditional RenderPass presentation (COLOR_ATTACHMENT_BIT; works on 100% of Mali/PanVK/PowerVR/Adreno GPUs)
        if (present_ready_ && img_idx < swap_framebuffers_.size() && swap_framebuffers_[img_idx] != VK_NULL_HANDLE) {
            VkSampler smp = use_linear ? present_linear_sampler_ : present_nearest_sampler_;
            VkDescriptorImageInfo pdi{ smp, present_view, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL };
            VkWriteDescriptorSet pwds{ VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET };
            pwds.dstSet = present_ds_[fi];
            pwds.dstBinding = 0;
            pwds.descriptorCount = 1;
            pwds.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
            pwds.pImageInfo = &pdi;
            vk_.updateDescriptorSets(device_, 1, &pwds, 0, nullptr);

            VkClearValue clear_black{};
            clear_black.color = {{0.0f, 0.0f, 0.0f, 1.0f}};
            VkRenderPassBeginInfo prpbi{ VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO };
            prpbi.renderPass = present_render_pass_;
            prpbi.framebuffer = swap_framebuffers_[img_idx];
            prpbi.renderArea = { {0, 0}, {swap_extent_.width, swap_extent_.height} };
            prpbi.clearValueCount = 1;
            prpbi.pClearValues = &clear_black;
            vk_.cmdBeginRenderPass(cmd, &prpbi, VK_SUBPASS_CONTENTS_INLINE);

            VkViewport pvp{ static_cast<float>(dx0), static_cast<float>(dy0),
                            static_cast<float>(dst_w), static_cast<float>(dst_h), 0.0f, 1.0f };
            VkRect2D psc{ {dx0, dy0}, {dst_w, dst_h} };
            vk_.cmdSetViewport(cmd, 0, 1, &pvp);
            vk_.cmdSetScissor(cmd, 0, 1, &psc);
            vk_.cmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, present_pipe_);
            vk_.cmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, present_pipe_layout_, 0, 1, &present_ds_[fi], 0, nullptr);

            VkPresentPushConstants ppc{};
            ppc.p0[0] = static_cast<float>(present_w);
            ppc.p0[1] = static_cast<float>(present_h);
            ppc.p0[2] = static_cast<float>(dst_w);
            ppc.p0[3] = static_cast<float>(dst_h);
            ppc.p1[0] = use_linear ? 1.0f : 0.0f;
            vk_.cmdPushConstants(cmd, present_pipe_layout_, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(VkPresentPushConstants), &ppc);
            vk_.cmdDraw(cmd, 4, 1, 0, 0);
            vk_.cmdEndRenderPass(cmd);
        } else {
            (void)swap_img;
            need_recreate_ = true;
        }

        // Update pp_prev_ on new emulation frame for FrameGen / FSR3 Temporal
        if (pp_prev_.image && (!pp_prev_valid_ || last_uploaded_seq_ != cur_seq)) {
            if (cur_src_layout != VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL) {
                transition_image(cmd, cur_src_img, cur_src_layout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                                 VK_ACCESS_TRANSFER_WRITE_BIT | VK_ACCESS_SHADER_READ_BIT,
                                 VK_ACCESS_TRANSFER_READ_BIT,
                                 VK_PIPELINE_STAGE_TRANSFER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
                                 VK_PIPELINE_STAGE_TRANSFER_BIT);
                cur_src_layout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
            }
            transition_image(cmd, pp_prev_.image, pp_prev_.layout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                             VK_ACCESS_SHADER_READ_BIT, VK_ACCESS_TRANSFER_WRITE_BIT,
                             VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,
                             VK_PIPELINE_STAGE_TRANSFER_BIT);
            VkImageCopy ic{};
            ic.srcSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 };
            ic.dstSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 };
            ic.extent = { static_cast<uint32_t>(w), static_cast<uint32_t>(h), 1 };
            vk_.cmdCopyImage(cmd, cur_src_img, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                             pp_prev_.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &ic);
            transition_image(cmd, pp_prev_.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                             VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT,
                             VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
            pp_prev_.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
            pp_prev_valid_ = true;
            last_uploaded_seq_ = cur_seq;
        }

        vk_.endCommandBuffer(cmd);

        VkSemaphore render_done = render_done_sems_[img_idx];
        VkPipelineStageFlags wait_stage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        VkSubmitInfo si{};
        si.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
        si.waitSemaphoreCount = 1;
        si.pWaitSemaphores = &avail_sem;
        si.pWaitDstStageMask = &wait_stage;
        si.commandBufferCount = 1;
        si.pCommandBuffers = &cmd;
        si.signalSemaphoreCount = 1;
        si.pSignalSemaphores = &render_done;

        if (vk_.resetFences(device_, 1, &fence) != VK_SUCCESS) {
            need_recreate_ = true;
            return true;
        }
        VkResult sr = vk_.queueSubmit(queue_, 1, &si, fence);
        if (sr != VK_SUCCESS) {
            recreate_frame_img_avail_locked(fi);
            need_recreate_ = true;
            if (fence) {
                vk_.destroyFence(device_, fence, nullptr);
                fence = VK_NULL_HANDLE;
            }
            VkFenceCreateInfo fence_ci{ VK_STRUCTURE_TYPE_FENCE_CREATE_INFO, nullptr, VK_FENCE_CREATE_SIGNALED_BIT };
            if (vk_.createFence(device_, &fence_ci, nullptr, &fence) != VK_SUCCESS) {
                fence = VK_NULL_HANDLE;
                ready_ = false;
                return false;
            }
            return true;
        }

        VkPresentInfoKHR pi{};
        pi.sType = VK_STRUCTURE_TYPE_PRESENT_INFO_KHR;
        pi.waitSemaphoreCount = 1;
        pi.pWaitSemaphores = &render_done;
        pi.swapchainCount = 1;
        pi.pSwapchains = &swapchain_;
        pi.pImageIndices = &img_idx;
        VkResult pr = vk_.queuePresentKHR(queue_, &pi);
        if (pr == VK_ERROR_OUT_OF_DATE_KHR) {
            need_recreate_ = true;
        } else if (pr == VK_ERROR_DEVICE_LOST) {
            ready_ = false;
            return false;
        } else if (pr == VK_SUCCESS || pr == VK_SUBOPTIMAL_KHR) {
            consecutive_timeouts_ = 0;
            consecutive_recreate_fails_ = 0;
        }
        cur_frame_ = (fi + 1) % kMaxFramesInFlight;
        return true;
    }

    void destroy() {
        std::lock_guard<std::mutex> lock(mu_);
        destroy_locked();
    }

    bool get_extent(int& out_w, int& out_h) {
        std::lock_guard<std::mutex> lock(mu_);
        if (!ready_ || swap_extent_.width == 0 || swap_extent_.height == 0) return false;
        out_w = static_cast<int>(swap_extent_.width);
        out_h = static_cast<int>(swap_extent_.height);
        return true;
    }

    std::string device_name() {
        std::lock_guard<std::mutex> lock(mu_);
        return device_name_;
    }

private:
    uint32_t find_mem_type(uint32_t bits, VkMemoryPropertyFlags flags) {
        for (uint32_t i = 0; i < mem_props_.memoryTypeCount; ++i) {
            if ((bits & (1u << i)) && (mem_props_.memoryTypes[i].propertyFlags & flags) == flags) {
                return i;
            }
        }
        if (flags & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) {
            for (uint32_t i = 0; i < mem_props_.memoryTypeCount; ++i) {
                if ((bits & (1u << i)) && (mem_props_.memoryTypes[i].propertyFlags & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT)) {
                    return i;
                }
            }
        }
        if (flags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT) {
            for (uint32_t i = 0; i < mem_props_.memoryTypeCount; ++i) {
                if (bits & (1u << i)) {
                    return i;
                }
            }
        }
        return UINT32_MAX;
    }

    void transition_image(VkCommandBuffer cmd, VkImage img, VkImageLayout old_l, VkImageLayout new_l,
                          VkAccessFlags src_acc, VkAccessFlags dst_acc,
                          VkPipelineStageFlags src_stage, VkPipelineStageFlags dst_stage) {
        if (old_l == new_l) return;
        VkImageMemoryBarrier b{};
        b.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
        b.oldLayout = old_l;
        b.newLayout = new_l;
        b.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        b.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        b.image = img;
        b.subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 };
        b.srcAccessMask = src_acc;
        b.dstAccessMask = dst_acc;
        vk_.cmdPipelineBarrier(cmd, src_stage, dst_stage, 0, 0, nullptr, 0, nullptr, 1, &b);
    }

    void init_pipeline_cache_locked() {
        if (!vk_.createPipelineCache) return;
        std::vector<uint8_t> init_data;
        if (!pipeline_cache_path_.empty()) {
            FILE* f = std::fopen(pipeline_cache_path_.c_str(), "rb");
            if (f) {
                std::fseek(f, 0, SEEK_END);
                long sz = std::ftell(f);
                std::fseek(f, 0, SEEK_SET);
                if (sz > 0 && sz < 32L * 1024L * 1024L) {
                    init_data.resize(static_cast<size_t>(sz));
                    if (std::fread(init_data.data(), init_data.size(), 1, f) != 1) {
                        init_data.clear();
                    }
                }
                std::fclose(f);
            }
        }
        VkPipelineCacheCreateInfo pcci{};
        pcci.sType = VK_STRUCTURE_TYPE_PIPELINE_CACHE_CREATE_INFO;
        pcci.initialDataSize = init_data.size();
        pcci.pInitialData = init_data.empty() ? nullptr : init_data.data();
        if (vk_.createPipelineCache(device_, &pcci, nullptr, &pipeline_cache_) != VK_SUCCESS) {
            pipeline_cache_ = VK_NULL_HANDLE;
        }
    }

    void save_and_destroy_pipeline_cache_locked() {
        if (!pipeline_cache_) return;
        if (!pipeline_cache_path_.empty() && vk_.getPipelineCacheData) {
            size_t sz = 0;
            if (vk_.getPipelineCacheData(device_, pipeline_cache_, &sz, nullptr) == VK_SUCCESS && sz > 0 && sz < 32u * 1024u * 1024u) {
                std::vector<uint8_t> buf(sz);
                if (vk_.getPipelineCacheData(device_, pipeline_cache_, &sz, buf.data()) == VK_SUCCESS && sz > 0) {
                    std::string tmp = pipeline_cache_path_ + ".tmp";
                    FILE* f = std::fopen(tmp.c_str(), "wb");
                    if (f) {
                        bool ok = std::fwrite(buf.data(), sz, 1, f) == 1;
                        std::fclose(f);
                        if (ok) std::rename(tmp.c_str(), pipeline_cache_path_.c_str());
                        else std::remove(tmp.c_str());
                    }
                }
            }
        }
        if (vk_.destroyPipelineCache) {
            vk_.destroyPipelineCache(device_, pipeline_cache_, nullptr);
        }
        pipeline_cache_ = VK_NULL_HANDLE;
    }

    bool create_shader_module_locked(const uint32_t* code, size_t bytes, VkShaderModule* out_mod) {
        if (!vk_.createShaderModule) return false;
        VkShaderModuleCreateInfo smci{};
        smci.sType = VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO;
        smci.codeSize = bytes;
        smci.pCode = code;
        return vk_.createShaderModule(device_, &smci, nullptr, out_mod) == VK_SUCCESS;
    }

    bool create_fullscreen_pipeline_locked(VkShaderModule vert_mod, VkShaderModule frag_mod,
                                           VkPipelineLayout layout, VkPipeline* out_pipe,
                                           VkRenderPass render_pass = VK_NULL_HANDLE) {
        VkPipelineShaderStageCreateInfo stages[2]{};
        stages[0].sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
        stages[0].stage = VK_SHADER_STAGE_VERTEX_BIT;
        stages[0].module = vert_mod;
        stages[0].pName = "main";
        stages[1].sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
        stages[1].stage = VK_SHADER_STAGE_FRAGMENT_BIT;
        stages[1].module = frag_mod;
        stages[1].pName = "main";

        VkPipelineVertexInputStateCreateInfo vi{ VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO };
        VkPipelineInputAssemblyStateCreateInfo ia{ VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO };
        ia.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP;

        VkPipelineViewportStateCreateInfo vp{ VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO };
        vp.viewportCount = 1;
        vp.scissorCount = 1;

        VkPipelineRasterizationStateCreateInfo rs{ VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO };
        rs.polygonMode = VK_POLYGON_MODE_FILL;
        rs.cullMode = VK_CULL_MODE_NONE;
        rs.frontFace = VK_FRONT_FACE_COUNTER_CLOCKWISE;
        rs.lineWidth = 1.0f;

        VkPipelineMultisampleStateCreateInfo ms{ VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO };
        ms.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;

        VkPipelineColorBlendAttachmentState cba{};
        cba.colorWriteMask = VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT |
                             VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
        VkPipelineColorBlendStateCreateInfo cb{ VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO };
        cb.attachmentCount = 1;
        cb.pAttachments = &cba;

        VkDynamicState dyn_states[2] = { VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR };
        VkPipelineDynamicStateCreateInfo dyn{ VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO };
        dyn.dynamicStateCount = 2;
        dyn.pDynamicStates = dyn_states;

        VkGraphicsPipelineCreateInfo gpci{};
        gpci.sType = VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO;
        gpci.stageCount = 2;
        gpci.pStages = stages;
        gpci.pVertexInputState = &vi;
        gpci.pInputAssemblyState = &ia;
        gpci.pViewportState = &vp;
        gpci.pRasterizationState = &rs;
        gpci.pMultisampleState = &ms;
        gpci.pColorBlendState = &cb;
        gpci.pDynamicState = &dyn;
        gpci.layout = layout;
        gpci.renderPass = (render_pass != VK_NULL_HANDLE) ? render_pass : pp_render_pass_;
        gpci.subpass = 0;

        return vk_.createGraphicsPipelines(device_, pipeline_cache_, 1, &gpci, nullptr, out_pipe) == VK_SUCCESS;
    }

    void init_gpu_postprocess_locked() {
        pp_gpu_ready_ = false;
        if (!vk_.createSampler || !vk_.createRenderPass || !vk_.createDescriptorSetLayout ||
            !vk_.createDescriptorPool || !vk_.allocateDescriptorSets || !vk_.updateDescriptorSets ||
            !vk_.createPipelineLayout || !vk_.createShaderModule || !vk_.createGraphicsPipelines ||
            !vk_.createFramebuffer || !vk_.createImageView || !vk_.cmdBeginRenderPass) {
            return;
        }

        auto make_sampler = [&](VkFilter flt, VkSampler* out) -> bool {
            VkSamplerCreateInfo sci{};
            sci.sType = VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO;
            sci.magFilter = flt;
            sci.minFilter = flt;
            sci.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
            sci.addressModeU = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            sci.addressModeV = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            sci.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            sci.maxLod = 1.0f;
            return vk_.createSampler(device_, &sci, nullptr, out) == VK_SUCCESS;
        };
        if (!make_sampler(VK_FILTER_NEAREST, &nearest_sampler_) ||
            !make_sampler(VK_FILTER_LINEAR, &linear_sampler_)) {
            destroy_gpu_postprocess_locked();
            return;
        }

        VkAttachmentDescription att{};
        att.format = VK_FORMAT_R8G8B8A8_UNORM;
        att.samples = VK_SAMPLE_COUNT_1_BIT;
        att.loadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
        att.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
        att.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
        att.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
        att.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        att.finalLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;

        VkAttachmentReference cref{ 0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL };
        VkSubpassDescription sub{};
        sub.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
        sub.colorAttachmentCount = 1;
        sub.pColorAttachments = &cref;

        VkSubpassDependency deps[2]{};
        deps[0].srcSubpass = VK_SUBPASS_EXTERNAL;
        deps[0].dstSubpass = 0;
        deps[0].srcStageMask = VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT;
        deps[0].dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        deps[0].srcAccessMask = VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_TRANSFER_READ_BIT;
        deps[0].dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
        deps[1].srcSubpass = 0;
        deps[1].dstSubpass = VK_SUBPASS_EXTERNAL;
        deps[1].srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        deps[1].dstStageMask = VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT;
        deps[1].srcAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
        deps[1].dstAccessMask = VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_TRANSFER_READ_BIT;

        VkRenderPassCreateInfo rpci{};
        rpci.sType = VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
        rpci.attachmentCount = 1;
        rpci.pAttachments = &att;
        rpci.subpassCount = 1;
        rpci.pSubpasses = &sub;
        rpci.dependencyCount = 2;
        rpci.pDependencies = deps;
        if (vk_.createRenderPass(device_, &rpci, nullptr, &pp_render_pass_) != VK_SUCCESS) {
            destroy_gpu_postprocess_locked();
            return;
        }

        VkDescriptorSetLayoutBinding bnds[3]{};
        for (uint32_t i = 0; i < 3; ++i) {
            bnds[i].binding = i;
            bnds[i].descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
            bnds[i].descriptorCount = 1;
            bnds[i].stageFlags = VK_SHADER_STAGE_FRAGMENT_BIT;
        }
        VkDescriptorSetLayoutCreateInfo dsl1{ VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO, nullptr, 0, 1, bnds };
        VkDescriptorSetLayoutCreateInfo dsl3{ VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO, nullptr, 0, 3, bnds };
        if (vk_.createDescriptorSetLayout(device_, &dsl1, nullptr, &ds_layout_1_) != VK_SUCCESS ||
            vk_.createDescriptorSetLayout(device_, &dsl3, nullptr, &ds_layout_3_) != VK_SUCCESS) {
            destroy_gpu_postprocess_locked();
            return;
        }

        VkPushConstantRange pcr{ VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(VkPushConstants) };
        VkPipelineLayoutCreateInfo pl1{ VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO, nullptr, 0, 1, &ds_layout_1_, 1, &pcr };
        VkPipelineLayoutCreateInfo pl3{ VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO, nullptr, 0, 1, &ds_layout_3_, 1, &pcr };
        if (vk_.createPipelineLayout(device_, &pl1, nullptr, &pipe_layout_1_) != VK_SUCCESS ||
            vk_.createPipelineLayout(device_, &pl3, nullptr, &pipe_layout_3_) != VK_SUCCESS) {
            destroy_gpu_postprocess_locked();
            return;
        }

        VkDescriptorPoolSize pool_sz{ VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 64 };
        VkDescriptorPoolCreateInfo dpci{};
        dpci.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO;
        dpci.maxSets = 24;
        dpci.poolSizeCount = 1;
        dpci.pPoolSizes = &pool_sz;
        if (vk_.createDescriptorPool(device_, &dpci, nullptr, &pp_desc_pool_) != VK_SUCCESS) {
            destroy_gpu_postprocess_locked();
            return;
        }

        auto alloc_sets = [&](VkDescriptorSetLayout layout, VkDescriptorSet* dst_arr) -> bool {
            std::array<VkDescriptorSetLayout, kMaxFramesInFlight> ls;
            ls.fill(layout);
            VkDescriptorSetAllocateInfo dsai{};
            dsai.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO;
            dsai.descriptorPool = pp_desc_pool_;
            dsai.descriptorSetCount = kMaxFramesInFlight;
            dsai.pSetLayouts = ls.data();
            return vk_.allocateDescriptorSets(device_, &dsai, dst_arr) == VK_SUCCESS;
        };
        if (!alloc_sets(ds_layout_3_, ds_fg_) ||
            !alloc_sets(ds_layout_1_, ds_easu_) ||
            !alloc_sets(ds_layout_3_, ds_temporal_) ||
            !alloc_sets(ds_layout_1_, ds_rcas_) ||
            !alloc_sets(ds_layout_1_, ds_3d_)) {
            destroy_gpu_postprocess_locked();
            return;
        }

        if (!create_shader_module_locked(kVkQuadVertSpv, kVkQuadVertSpv_bytes, &mod_quad_) ||
            !create_shader_module_locked(kVkFrameGenFragSpv, kVkFrameGenFragSpv_bytes, &mod_fg_) ||
            !create_shader_module_locked(kVkFsr1EasuFragSpv, kVkFsr1EasuFragSpv_bytes, &mod_easu_) ||
            !create_shader_module_locked(kVkFsr3TemporalFragSpv, kVkFsr3TemporalFragSpv_bytes, &mod_temporal_) ||
            !create_shader_module_locked(kVkFsrRcasFragSpv, kVkFsrRcasFragSpv_bytes, &mod_rcas_) ||
            !create_shader_module_locked(kVkDepth3dFragSpv, kVkDepth3dFragSpv_bytes, &mod_3d_)) {
            destroy_gpu_postprocess_locked();
            return;
        }

        if (!create_fullscreen_pipeline_locked(mod_quad_, mod_fg_, pipe_layout_3_, &pipe_fg_) ||
            !create_fullscreen_pipeline_locked(mod_quad_, mod_easu_, pipe_layout_1_, &pipe_easu_) ||
            !create_fullscreen_pipeline_locked(mod_quad_, mod_temporal_, pipe_layout_3_, &pipe_temporal_) ||
            !create_fullscreen_pipeline_locked(mod_quad_, mod_rcas_, pipe_layout_1_, &pipe_rcas_) ||
            !create_fullscreen_pipeline_locked(mod_quad_, mod_3d_, pipe_layout_1_, &pipe_3d_)) {
            destroy_gpu_postprocess_locked();
            return;
        }

        pp_gpu_ready_ = true;
    }

    void destroy_offscreen_target_locked(OffscreenTarget& t) {
        if (!device_) return;
        if (t.framebuffer) { vk_.destroyFramebuffer(device_, t.framebuffer, nullptr); t.framebuffer = VK_NULL_HANDLE; }
        if (t.view) { vk_.destroyImageView(device_, t.view, nullptr); t.view = VK_NULL_HANDLE; }
        if (t.image) { vk_.destroyImage(device_, t.image, nullptr); t.image = VK_NULL_HANDLE; }
        if (t.memory) { vk_.freeMemory(device_, t.memory, nullptr); t.memory = VK_NULL_HANDLE; }
        t.layout = VK_IMAGE_LAYOUT_UNDEFINED;
        t.width = t.height = 0;
    }

    bool ensure_offscreen_target_locked(OffscreenTarget& t, uint32_t w, uint32_t h) {
        if (!pp_gpu_ready_ || w == 0 || h == 0) return false;
        if (t.image && t.view && t.framebuffer && t.width == w && t.height == h) return true;
        vk_.deviceWaitIdle(device_);
        destroy_offscreen_target_locked(t);

        VkImageCreateInfo ici{};
        ici.sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO;
        ici.imageType = VK_IMAGE_TYPE_2D;
        ici.format = VK_FORMAT_R8G8B8A8_UNORM;
        ici.extent = { w, h, 1 };
        ici.mipLevels = 1;
        ici.arrayLayers = 1;
        ici.samples = VK_SAMPLE_COUNT_1_BIT;
        ici.tiling = VK_IMAGE_TILING_OPTIMAL;
        ici.usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT |
                    VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
        ici.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        if (vk_.createImage(device_, &ici, nullptr, &t.image) != VK_SUCCESS) return false;

        VkMemoryRequirements req{};
        vk_.getImageMemoryRequirements(device_, t.image, &req);
        uint32_t memType = find_mem_type(req.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        if (memType == UINT32_MAX) { destroy_offscreen_target_locked(t); return false; }
        VkMemoryAllocateInfo ai{ VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, nullptr, req.size, memType };
        if (vk_.allocateMemory(device_, &ai, nullptr, &t.memory) != VK_SUCCESS ||
            vk_.bindImageMemory(device_, t.image, t.memory, 0) != VK_SUCCESS) {
            destroy_offscreen_target_locked(t);
            return false;
        }

        VkImageViewCreateInfo ivci{};
        ivci.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
        ivci.image = t.image;
        ivci.viewType = VK_IMAGE_VIEW_TYPE_2D;
        ivci.format = VK_FORMAT_R8G8B8A8_UNORM;
        ivci.subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 };
        if (vk_.createImageView(device_, &ivci, nullptr, &t.view) != VK_SUCCESS) {
            destroy_offscreen_target_locked(t);
            return false;
        }

        VkFramebufferCreateInfo fbci{};
        fbci.sType = VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
        fbci.renderPass = pp_render_pass_;
        fbci.attachmentCount = 1;
        fbci.pAttachments = &t.view;
        fbci.width = w;
        fbci.height = h;
        fbci.layers = 1;
        if (vk_.createFramebuffer(device_, &fbci, nullptr, &t.framebuffer) != VK_SUCCESS) {
            destroy_offscreen_target_locked(t);
            return false;
        }
        t.width = w;
        t.height = h;
        t.layout = VK_IMAGE_LAYOUT_UNDEFINED;
        return true;
    }

    void run_single_pass(VkCommandBuffer cmd, VkPipeline pipe, VkDescriptorSet ds,
                         OffscreenTarget& dst, VkImageView src_view, VkSampler smp,
                         const VkPushConstants& pc) {
        VkDescriptorImageInfo di{ smp, src_view, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL };
        VkWriteDescriptorSet wds{ VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET };
        wds.dstSet = ds;
        wds.dstBinding = 0;
        wds.descriptorCount = 1;
        wds.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
        wds.pImageInfo = &di;
        vk_.updateDescriptorSets(device_, 1, &wds, 0, nullptr);

        VkRenderPassBeginInfo rpbi{ VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO };
        rpbi.renderPass = pp_render_pass_;
        rpbi.framebuffer = dst.framebuffer;
        rpbi.renderArea = { {0, 0}, {dst.width, dst.height} };
        vk_.cmdBeginRenderPass(cmd, &rpbi, VK_SUBPASS_CONTENTS_INLINE);

        VkViewport vp{ 0.0f, 0.0f, static_cast<float>(dst.width), static_cast<float>(dst.height), 0.0f, 1.0f };
        VkRect2D sc{ {0, 0}, {dst.width, dst.height} };
        vk_.cmdSetViewport(cmd, 0, 1, &vp);
        vk_.cmdSetScissor(cmd, 0, 1, &sc);
        vk_.cmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipe);
        vk_.cmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipe_layout_1_, 0, 1, &ds, 0, nullptr);
        vk_.cmdPushConstants(cmd, pipe_layout_1_, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(VkPushConstants), &pc);
        vk_.cmdDraw(cmd, 4, 1, 0, 0);
        vk_.cmdEndRenderPass(cmd);
        dst.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    }

    void run_triple_pass(VkCommandBuffer cmd, VkPipeline pipe, VkDescriptorSet ds,
                         OffscreenTarget& dst, VkImageView v0, VkImageView v1, VkImageView v2,
                         VkSampler smp, const VkPushConstants& pc) {
        VkDescriptorImageInfo dis[3] = {
            { smp, v0, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL },
            { smp, v1, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL },
            { smp, v2, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL },
        };
        VkWriteDescriptorSet wds[3]{};
        for (uint32_t i = 0; i < 3; ++i) {
            wds[i].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
            wds[i].dstSet = ds;
            wds[i].dstBinding = i;
            wds[i].descriptorCount = 1;
            wds[i].descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
            wds[i].pImageInfo = &dis[i];
        }
        vk_.updateDescriptorSets(device_, 3, wds, 0, nullptr);

        VkRenderPassBeginInfo rpbi{ VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO };
        rpbi.renderPass = pp_render_pass_;
        rpbi.framebuffer = dst.framebuffer;
        rpbi.renderArea = { {0, 0}, {dst.width, dst.height} };
        vk_.cmdBeginRenderPass(cmd, &rpbi, VK_SUBPASS_CONTENTS_INLINE);

        VkViewport vp{ 0.0f, 0.0f, static_cast<float>(dst.width), static_cast<float>(dst.height), 0.0f, 1.0f };
        VkRect2D sc{ {0, 0}, {dst.width, dst.height} };
        vk_.cmdSetViewport(cmd, 0, 1, &vp);
        vk_.cmdSetScissor(cmd, 0, 1, &sc);
        vk_.cmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipe);
        vk_.cmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipe_layout_3_, 0, 1, &ds, 0, nullptr);
        vk_.cmdPushConstants(cmd, pipe_layout_3_, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(VkPushConstants), &pc);
        vk_.cmdDraw(cmd, 4, 1, 0, 0);
        vk_.cmdEndRenderPass(cmd);
        dst.layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    }

    void destroy_gpu_postprocess_locked() {
        pp_gpu_ready_ = false;
        destroy_offscreen_target_locked(pp_prev_);
        destroy_offscreen_target_locked(pp_fg_);
        destroy_offscreen_target_locked(pp_stage_);
        destroy_offscreen_target_locked(pp_history_);
        destroy_offscreen_target_locked(pp_rcas_);
        destroy_offscreen_target_locked(pp_3d_);
        if (device_) {
            auto dp = [&](VkPipeline& p) { if (p && vk_.destroyPipeline) { vk_.destroyPipeline(device_, p, nullptr); p = VK_NULL_HANDLE; } };
            auto dm = [&](VkShaderModule& m) { if (m && vk_.destroyShaderModule) { vk_.destroyShaderModule(device_, m, nullptr); m = VK_NULL_HANDLE; } };
            dp(pipe_fg_); dp(pipe_easu_); dp(pipe_temporal_); dp(pipe_rcas_); dp(pipe_3d_);
            dm(mod_quad_); dm(mod_fg_); dm(mod_easu_); dm(mod_temporal_); dm(mod_rcas_); dm(mod_3d_);
            if (pp_desc_pool_ && vk_.destroyDescriptorPool) { vk_.destroyDescriptorPool(device_, pp_desc_pool_, nullptr); pp_desc_pool_ = VK_NULL_HANDLE; }
            if (pipe_layout_1_ && vk_.destroyPipelineLayout) { vk_.destroyPipelineLayout(device_, pipe_layout_1_, nullptr); pipe_layout_1_ = VK_NULL_HANDLE; }
            if (pipe_layout_3_ && vk_.destroyPipelineLayout) { vk_.destroyPipelineLayout(device_, pipe_layout_3_, nullptr); pipe_layout_3_ = VK_NULL_HANDLE; }
            if (ds_layout_1_ && vk_.destroyDescriptorSetLayout) { vk_.destroyDescriptorSetLayout(device_, ds_layout_1_, nullptr); ds_layout_1_ = VK_NULL_HANDLE; }
            if (ds_layout_3_ && vk_.destroyDescriptorSetLayout) { vk_.destroyDescriptorSetLayout(device_, ds_layout_3_, nullptr); ds_layout_3_ = VK_NULL_HANDLE; }
            if (pp_render_pass_ && vk_.destroyRenderPass) { vk_.destroyRenderPass(device_, pp_render_pass_, nullptr); pp_render_pass_ = VK_NULL_HANDLE; }
            if (nearest_sampler_ && vk_.destroySampler) { vk_.destroySampler(device_, nearest_sampler_, nullptr); nearest_sampler_ = VK_NULL_HANDLE; }
            if (linear_sampler_ && vk_.destroySampler) { vk_.destroySampler(device_, linear_sampler_, nullptr); linear_sampler_ = VK_NULL_HANDLE; }
        }
    }

    void destroy_swapchain_views_locked() {
        if (!device_) return;
        for (VkFramebuffer fb : swap_framebuffers_) {
            if (fb && vk_.destroyFramebuffer) vk_.destroyFramebuffer(device_, fb, nullptr);
        }
        swap_framebuffers_.clear();
        for (VkImageView iv : swap_views_) {
            if (iv && vk_.destroyImageView) vk_.destroyImageView(device_, iv, nullptr);
        }
        swap_views_.clear();
    }

    void destroy_present_pipeline_locked() {
        present_ready_ = false;
        destroy_swapchain_views_locked();
        if (device_) {
            if (present_pipe_ && vk_.destroyPipeline) { vk_.destroyPipeline(device_, present_pipe_, nullptr); present_pipe_ = VK_NULL_HANDLE; }
            if (present_mod_vert_ && vk_.destroyShaderModule) { vk_.destroyShaderModule(device_, present_mod_vert_, nullptr); present_mod_vert_ = VK_NULL_HANDLE; }
            if (present_mod_frag_ && vk_.destroyShaderModule) { vk_.destroyShaderModule(device_, present_mod_frag_, nullptr); present_mod_frag_ = VK_NULL_HANDLE; }
            if (present_desc_pool_ && vk_.destroyDescriptorPool) { vk_.destroyDescriptorPool(device_, present_desc_pool_, nullptr); present_desc_pool_ = VK_NULL_HANDLE; }
            if (present_pipe_layout_ && vk_.destroyPipelineLayout) { vk_.destroyPipelineLayout(device_, present_pipe_layout_, nullptr); present_pipe_layout_ = VK_NULL_HANDLE; }
            if (present_ds_layout_ && vk_.destroyDescriptorSetLayout) { vk_.destroyDescriptorSetLayout(device_, present_ds_layout_, nullptr); present_ds_layout_ = VK_NULL_HANDLE; }
            if (present_render_pass_ && vk_.destroyRenderPass) { vk_.destroyRenderPass(device_, present_render_pass_, nullptr); present_render_pass_ = VK_NULL_HANDLE; }
            if (present_nearest_sampler_ && vk_.destroySampler) { vk_.destroySampler(device_, present_nearest_sampler_, nullptr); present_nearest_sampler_ = VK_NULL_HANDLE; }
            if (present_linear_sampler_ && vk_.destroySampler) { vk_.destroySampler(device_, present_linear_sampler_, nullptr); present_linear_sampler_ = VK_NULL_HANDLE; }
        }
        present_format_ = VK_FORMAT_UNDEFINED;
    }

    bool init_present_pipeline_locked(VkFormat fmt) {
        if (present_ready_ && present_format_ == fmt) return true;
        destroy_present_pipeline_locked();

        auto make_sampler = [&](VkFilter flt, VkSampler* out) -> bool {
            VkSamplerCreateInfo sci{};
            sci.sType = VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO;
            sci.magFilter = flt;
            sci.minFilter = flt;
            sci.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
            sci.addressModeU = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            sci.addressModeV = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            sci.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            sci.maxLod = 1.0f;
            return vk_.createSampler(device_, &sci, nullptr, out) == VK_SUCCESS;
        };
        if (!make_sampler(VK_FILTER_NEAREST, &present_nearest_sampler_) ||
            !make_sampler(VK_FILTER_LINEAR, &present_linear_sampler_)) {
            destroy_present_pipeline_locked();
            return false;
        }

        VkAttachmentDescription att{};
        att.format = fmt;
        att.samples = VK_SAMPLE_COUNT_1_BIT;
        att.loadOp = VK_ATTACHMENT_LOAD_OP_CLEAR;
        att.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
        att.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
        att.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
        att.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        att.finalLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;

        VkAttachmentReference cref{ 0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL };
        VkSubpassDescription sub{};
        sub.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
        sub.colorAttachmentCount = 1;
        sub.pColorAttachments = &cref;

        VkSubpassDependency deps[2]{};
        deps[0].srcSubpass = VK_SUBPASS_EXTERNAL;
        deps[0].dstSubpass = 0;
        deps[0].srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT;
        deps[0].dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        deps[0].srcAccessMask = VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_TRANSFER_WRITE_BIT;
        deps[0].dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
        deps[1].srcSubpass = 0;
        deps[1].dstSubpass = VK_SUBPASS_EXTERNAL;
        deps[1].srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        deps[1].dstStageMask = VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT;
        deps[1].srcAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
        deps[1].dstAccessMask = 0;

        VkRenderPassCreateInfo rpci{};
        rpci.sType = VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
        rpci.attachmentCount = 1;
        rpci.pAttachments = &att;
        rpci.subpassCount = 1;
        rpci.pSubpasses = &sub;
        rpci.dependencyCount = 2;
        rpci.pDependencies = deps;
        if (vk_.createRenderPass(device_, &rpci, nullptr, &present_render_pass_) != VK_SUCCESS) {
            destroy_present_pipeline_locked();
            return false;
        }

        VkDescriptorSetLayoutBinding bnd{};
        bnd.binding = 0;
        bnd.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
        bnd.descriptorCount = 1;
        bnd.stageFlags = VK_SHADER_STAGE_FRAGMENT_BIT;
        VkDescriptorSetLayoutCreateInfo dsl{ VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO, nullptr, 0, 1, &bnd };
        if (vk_.createDescriptorSetLayout(device_, &dsl, nullptr, &present_ds_layout_) != VK_SUCCESS) {
            destroy_present_pipeline_locked();
            return false;
        }

        VkPushConstantRange pcr{ VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(VkPresentPushConstants) };
        VkPipelineLayoutCreateInfo pl{ VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO, nullptr, 0, 1, &present_ds_layout_, 1, &pcr };
        if (vk_.createPipelineLayout(device_, &pl, nullptr, &present_pipe_layout_) != VK_SUCCESS) {
            destroy_present_pipeline_locked();
            return false;
        }

        VkDescriptorPoolSize pool_sz{ VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, kMaxFramesInFlight };
        VkDescriptorPoolCreateInfo dpci{};
        dpci.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO;
        dpci.maxSets = kMaxFramesInFlight;
        dpci.poolSizeCount = 1;
        dpci.pPoolSizes = &pool_sz;
        if (vk_.createDescriptorPool(device_, &dpci, nullptr, &present_desc_pool_) != VK_SUCCESS) {
            destroy_present_pipeline_locked();
            return false;
        }

        std::array<VkDescriptorSetLayout, kMaxFramesInFlight> ls;
        ls.fill(present_ds_layout_);
        VkDescriptorSetAllocateInfo dsai{};
        dsai.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO;
        dsai.descriptorPool = present_desc_pool_;
        dsai.descriptorSetCount = kMaxFramesInFlight;
        dsai.pSetLayouts = ls.data();
        if (vk_.allocateDescriptorSets(device_, &dsai, present_ds_) != VK_SUCCESS) {
            destroy_present_pipeline_locked();
            return false;
        }

        if (!create_shader_module_locked(kStormVkPresentVertSpv, sizeof(kStormVkPresentVertSpv), &present_mod_vert_) ||
            !create_shader_module_locked(kStormVkPresentFragSpv, sizeof(kStormVkPresentFragSpv), &present_mod_frag_)) {
            destroy_present_pipeline_locked();
            return false;
        }

        if (!create_fullscreen_pipeline_locked(present_mod_vert_, present_mod_frag_, present_pipe_layout_, &present_pipe_, present_render_pass_)) {
            destroy_present_pipeline_locked();
            return false;
        }

        present_format_ = fmt;
        present_ready_ = true;
        return true;
    }

    void recreate_frame_img_avail_locked(int fi) {
        if (!device_ || fi < 0 || fi >= kMaxFramesInFlight) return;
        if (img_avail_sem_[fi] && vk_.destroySemaphore) {
            vk_.destroySemaphore(device_, img_avail_sem_[fi], nullptr);
            img_avail_sem_[fi] = VK_NULL_HANDLE;
        }
        if (vk_.createSemaphore) {
            VkSemaphoreCreateInfo sci{ VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, nullptr, 0 };
            vk_.createSemaphore(device_, &sci, nullptr, &img_avail_sem_[fi]);
        }
    }

    bool recreate_swapchain_locked() {
        if (device_) vk_.deviceWaitIdle(device_);
        librashader_reset_vk();
        destroy_swapchain_views_locked();

        VkSurfaceCapabilitiesKHR caps{};
        if (vk_.getPhysicalDeviceSurfaceCapabilitiesKHR(phys_, surface_, &caps) != VK_SUCCESS) return false;

        const VkSurfaceTransformFlagBitsKHR pre_transform =
            (caps.supportedTransforms & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR)
                ? VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR
                : caps.currentTransform;

        const uint32_t win_w = static_cast<uint32_t>(std::max(1, ANativeWindow_getWidth(window_)));
        const uint32_t win_h = static_cast<uint32_t>(std::max(1, ANativeWindow_getHeight(window_)));
        const bool rot90 = (caps.currentTransform & (VK_SURFACE_TRANSFORM_ROTATE_90_BIT_KHR | VK_SURFACE_TRANSFORM_ROTATE_270_BIT_KHR)) != 0;
        const bool want_rot_swap = rot90 && (pre_transform == VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR);
        const uint32_t max_w = std::max(caps.minImageExtent.width, want_rot_swap ? std::max(caps.maxImageExtent.width, caps.maxImageExtent.height) : caps.maxImageExtent.width);
        const uint32_t max_h = std::max(caps.minImageExtent.height, want_rot_swap ? std::max(caps.maxImageExtent.width, caps.maxImageExtent.height) : caps.maxImageExtent.height);
        if (pre_transform == caps.currentTransform &&
            caps.currentExtent.width > 0 && caps.currentExtent.height > 0 &&
            caps.currentExtent.width != UINT32_MAX && caps.currentExtent.height != UINT32_MAX) {
            swap_extent_ = caps.currentExtent;
        } else {
            swap_extent_.width = std::clamp(win_w, caps.minImageExtent.width, max_w);
            swap_extent_.height = std::clamp(win_h, caps.minImageExtent.height, max_h);
        }
        surface_w_ = static_cast<int>(swap_extent_.width);
        surface_h_ = static_cast<int>(swap_extent_.height);

        uint32_t fmt_count = 0;
        vk_.getPhysicalDeviceSurfaceFormatsKHR(phys_, surface_, &fmt_count, nullptr);
        std::vector<VkSurfaceFormatKHR> fmts(fmt_count);
        if (fmt_count > 0) vk_.getPhysicalDeviceSurfaceFormatsKHR(phys_, surface_, &fmt_count, fmts.data());

        // Filter out problematic A8B8G8R8_PACK32 formats and rank safe formats
        auto is_problematic_fmt = [](VkFormat f) {
            return f == VK_FORMAT_A8B8G8R8_UNORM_PACK32 || f == VK_FORMAT_A8B8G8R8_SRGB_PACK32;
        };
        std::vector<VkSurfaceFormatKHR> ranked_fmts;
        if (fmts.empty() || (fmts.size() == 1 && fmts[0].format == VK_FORMAT_UNDEFINED)) {
            VkColorSpaceKHR cs_def = fmts.empty() ? VK_COLOR_SPACE_SRGB_NONLINEAR_KHR : fmts[0].colorSpace;
            ranked_fmts.push_back({ VK_FORMAT_R8G8B8A8_UNORM, cs_def });
            ranked_fmts.push_back({ VK_FORMAT_B8G8R8A8_UNORM, cs_def });
            ranked_fmts.push_back({ VK_FORMAT_R8G8B8A8_SRGB, cs_def });
            ranked_fmts.push_back({ VK_FORMAT_B8G8R8A8_SRGB, cs_def });
            ranked_fmts.push_back({ VK_FORMAT_R5G6B5_UNORM_PACK16, cs_def });
        } else {
            static constexpr VkFormat kPreferred[] = {
                VK_FORMAT_R8G8B8A8_UNORM,
                VK_FORMAT_B8G8R8A8_UNORM,
                VK_FORMAT_R8G8B8A8_SRGB,
                VK_FORMAT_B8G8R8A8_SRGB,
                VK_FORMAT_R5G6B5_UNORM_PACK16,
            };
            auto add_unique = [&](const VkSurfaceFormatKHR& sf) {
                for (const auto& x : ranked_fmts) {
                    if (x.format == sf.format && x.colorSpace == sf.colorSpace) return;
                }
                ranked_fmts.push_back(sf);
            };
            for (VkFormat pref : kPreferred) {
                for (const auto& f : fmts) {
                    if (f.format == pref && f.colorSpace == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR) add_unique(f);
                }
                for (const auto& f : fmts) {
                    if (f.format == pref) add_unique(f);
                }
            }
            for (const auto& f : fmts) {
                if (!is_problematic_fmt(f.format)) add_unique(f);
            }
            if (ranked_fmts.empty()) {
                for (const auto& f : fmts) add_unique(f);
            }
        }

        uint32_t img_count = std::max(3u, caps.minImageCount);
        if (caps.maxImageCount > 0 && img_count > caps.maxImageCount) img_count = caps.maxImageCount;

        VkCompositeAlphaFlagBitsKHR comp_alpha = VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
        if (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR) comp_alpha = VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
        else if (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR) comp_alpha = VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
        else if (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR) comp_alpha = VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR;
        else if (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_POST_MULTIPLIED_BIT_KHR) comp_alpha = VK_COMPOSITE_ALPHA_POST_MULTIPLIED_BIT_KHR;

        mailbox_supported_ = false;
        immediate_supported_ = false;
        bool fifo_relaxed_supported = false;
        if (vk_.getPhysicalDeviceSurfacePresentModesKHR) {
            uint32_t pm_count = 0;
            if (vk_.getPhysicalDeviceSurfacePresentModesKHR(phys_, surface_, &pm_count, nullptr) == VK_SUCCESS && pm_count > 0) {
                std::vector<VkPresentModeKHR> pms(pm_count);
                if (vk_.getPhysicalDeviceSurfacePresentModesKHR(phys_, surface_, &pm_count, pms.data()) == VK_SUCCESS) {
                    for (VkPresentModeKHR pm : pms) {
                        if (pm == VK_PRESENT_MODE_MAILBOX_KHR) mailbox_supported_ = true;
                        else if (pm == VK_PRESENT_MODE_IMMEDIATE_KHR) immediate_supported_ = true;
                        else if (pm == VK_PRESENT_MODE_FIFO_RELAXED_KHR) fifo_relaxed_supported = true;
                    }
                }
            }
        }
        const bool ff_active = (pp_get_fast_forward() > 1.05f);
        const std::vector<VkPresentModeKHR> ranked_pms = [&]() {
            std::vector<VkPresentModeKHR> pms;
            if (mailbox_supported_) pms.push_back(VK_PRESENT_MODE_MAILBOX_KHR);
            if (ff_active && immediate_supported_) {
                pms.push_back(VK_PRESENT_MODE_IMMEDIATE_KHR);
            }
            if (fifo_relaxed_supported) pms.push_back(VK_PRESENT_MODE_FIFO_RELAXED_KHR);
            pms.push_back(VK_PRESENT_MODE_FIFO_KHR);
            if (!ff_active && immediate_supported_) {
                pms.push_back(VK_PRESENT_MODE_IMMEDIATE_KHR);
            }
            return pms;
        }();

        if ((caps.supportedUsageFlags & VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT) == 0) {
            LOGE("Vulkan surface does not support VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT");
            return false;
        }
        VkImageUsageFlags swap_usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
        if (caps.supportedUsageFlags & VK_IMAGE_USAGE_TRANSFER_DST_BIT) {
            swap_usage |= VK_IMAGE_USAGE_TRANSFER_DST_BIT;
        }

        VkSwapchainKHR old_swapchain = swapchain_;
        VkSwapchainKHR new_swapchain = VK_NULL_HANDLE;
        VkFormat chosen_fmt = ranked_fmts[0].format;
        VkPresentModeKHR chosen_pm = VK_PRESENT_MODE_FIFO_KHR;

        auto try_create_pairs = [&](VkSwapchainKHR old_sc) -> bool {
            for (VkPresentModeKHR pm : ranked_pms) {
                for (const auto& sf : ranked_fmts) {
                    VkSwapchainCreateInfoKHR sci{};
                    sci.sType = VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR;
                    sci.surface = surface_;
                    sci.minImageCount = img_count;
                    sci.imageFormat = sf.format;
                    sci.imageColorSpace = sf.colorSpace;
                    sci.imageExtent = swap_extent_;
                    sci.imageArrayLayers = 1;
                    sci.imageUsage = swap_usage;
                    sci.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
                    sci.preTransform = pre_transform;
                    sci.compositeAlpha = comp_alpha;
                    sci.presentMode = pm;
                    sci.clipped = VK_TRUE;
                    sci.oldSwapchain = old_sc;

                    if (vk_.createSwapchainKHR(device_, &sci, nullptr, &new_swapchain) == VK_SUCCESS && new_swapchain != VK_NULL_HANDLE) {
                        chosen_fmt = sf.format;
                        chosen_pm = pm;
                        return true;
                    }
                }
            }
            return false;
        };

        bool created = try_create_pairs(old_swapchain);
        if (!created && old_swapchain != VK_NULL_HANDLE) {
            vk_.destroySwapchainKHR(device_, old_swapchain, nullptr);
            old_swapchain = VK_NULL_HANDLE;
            swapchain_ = VK_NULL_HANDLE;
            created = try_create_pairs(VK_NULL_HANDLE);
        }
        if (!created) {
            if (old_swapchain != VK_NULL_HANDLE) {
                vk_.destroySwapchainKHR(device_, old_swapchain, nullptr);
                swapchain_ = VK_NULL_HANDLE;
            }
            return false;
        }
        if (old_swapchain != VK_NULL_HANDLE) {
            vk_.destroySwapchainKHR(device_, old_swapchain, nullptr);
        }
        swapchain_ = new_swapchain;
        swap_format_ = chosen_fmt;
        swapchain_present_mode_ = chosen_pm;
        swapchain_ff_active_ = ff_active;

        if (!init_present_pipeline_locked(swap_format_)) {
            return false;
        }

        uint32_t sc_cnt = 0;
        vk_.getSwapchainImagesKHR(device_, swapchain_, &sc_cnt, nullptr);
        swap_images_.resize(sc_cnt);
        if (sc_cnt > 0) vk_.getSwapchainImagesKHR(device_, swapchain_, &sc_cnt, swap_images_.data());

        swap_views_.assign(swap_images_.size(), VK_NULL_HANDLE);
        swap_framebuffers_.assign(swap_images_.size(), VK_NULL_HANDLE);
        for (size_t i = 0; i < swap_images_.size(); ++i) {
            VkImageViewCreateInfo ivci{};
            ivci.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
            ivci.image = swap_images_[i];
            ivci.viewType = VK_IMAGE_VIEW_TYPE_2D;
            ivci.format = swap_format_;
            ivci.subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 };
            if (vk_.createImageView(device_, &ivci, nullptr, &swap_views_[i]) != VK_SUCCESS) {
                destroy_swapchain_views_locked();
                return false;
            }
            VkFramebufferCreateInfo fbci{};
            fbci.sType = VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
            fbci.renderPass = present_render_pass_;
            fbci.attachmentCount = 1;
            fbci.pAttachments = &swap_views_[i];
            fbci.width = swap_extent_.width;
            fbci.height = swap_extent_.height;
            fbci.layers = 1;
            if (vk_.createFramebuffer(device_, &fbci, nullptr, &swap_framebuffers_[i]) != VK_SUCCESS) {
                destroy_swapchain_views_locked();
                return false;
            }
        }

        for (VkSemaphore s : render_done_sems_) {
            if (s) vk_.destroySemaphore(device_, s, nullptr);
        }
        render_done_sems_.assign(swap_images_.size(), VK_NULL_HANDLE);
        VkSemaphoreCreateInfo sem_ci{ VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, nullptr, 0 };
        for (size_t i = 0; i < swap_images_.size(); ++i) {
            if (vk_.createSemaphore(device_, &sem_ci, nullptr, &render_done_sems_[i]) != VK_SUCCESS) {
                return false;
            }
        }
        return !swap_images_.empty();
    }

    bool ensure_source_image_locked(int fi, uint32_t w, uint32_t h) {
        if (src_img_[fi] && src_w_[fi] == w && src_h_[fi] == h) return true;
        if (src_img_[fi] != VK_NULL_HANDLE && in_flight_fence_[fi] != VK_NULL_HANDLE) {
            vk_.waitForFences(device_, 1, &in_flight_fence_[fi], VK_TRUE, 250000000ULL);
        }
        destroy_source_slot_locked(fi);

        VkDeviceSize bytes = static_cast<VkDeviceSize>(w) * static_cast<VkDeviceSize>(h) * 4;
        VkBufferCreateInfo bci{};
        bci.sType = VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO;
        bci.size = bytes;
        bci.usage = VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
        bci.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
        if (vk_.createBuffer(device_, &bci, nullptr, &staging_buf_[fi]) != VK_SUCCESS) {
            destroy_source_slot_locked(fi);
            return false;
        }

        VkMemoryRequirements breq{};
        vk_.getBufferMemoryRequirements(device_, staging_buf_[fi], &breq);
        uint32_t memType = find_mem_type(breq.memoryTypeBits, VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        if (memType == UINT32_MAX) { destroy_source_slot_locked(fi); return false; }
        VkMemoryAllocateInfo bai{ VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, nullptr, breq.size, memType };
        if (vk_.allocateMemory(device_, &bai, nullptr, &staging_mem_[fi]) != VK_SUCCESS ||
            vk_.bindBufferMemory(device_, staging_buf_[fi], staging_mem_[fi], 0) != VK_SUCCESS ||
            vk_.mapMemory(device_, staging_mem_[fi], 0, bytes, 0, &mapped_ptr_[fi]) != VK_SUCCESS || !mapped_ptr_[fi]) {
            mapped_ptr_[fi] = nullptr;
            destroy_source_slot_locked(fi);
            return false;
        }

        VkImageCreateInfo ici{};
        ici.sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO;
        ici.imageType = VK_IMAGE_TYPE_2D;
        ici.format = VK_FORMAT_R8G8B8A8_UNORM;
        ici.extent = { w, h, 1 };
        ici.mipLevels = 1;
        ici.arrayLayers = 1;
        ici.samples = VK_SAMPLE_COUNT_1_BIT;
        ici.tiling = VK_IMAGE_TILING_OPTIMAL;
        ici.usage = VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
        ici.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        if (vk_.createImage(device_, &ici, nullptr, &src_img_[fi]) != VK_SUCCESS) {
            destroy_source_slot_locked(fi);
            return false;
        }

        VkMemoryRequirements ireq{};
        vk_.getImageMemoryRequirements(device_, src_img_[fi], &ireq);
        uint32_t imgMemType = find_mem_type(ireq.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        if (imgMemType == UINT32_MAX) { destroy_source_slot_locked(fi); return false; }
        VkMemoryAllocateInfo iai{ VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, nullptr, ireq.size, imgMemType };
        if (vk_.allocateMemory(device_, &iai, nullptr, &src_mem_[fi]) != VK_SUCCESS ||
            vk_.bindImageMemory(device_, src_img_[fi], src_mem_[fi], 0) != VK_SUCCESS) {
            destroy_source_slot_locked(fi);
            return false;
        }

        if (vk_.createImageView) {
            VkImageViewCreateInfo ivci{};
            ivci.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
            ivci.image = src_img_[fi];
            ivci.viewType = VK_IMAGE_VIEW_TYPE_2D;
            ivci.format = VK_FORMAT_R8G8B8A8_UNORM;
            ivci.subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 };
            if (vk_.createImageView(device_, &ivci, nullptr, &src_view_[fi]) != VK_SUCCESS) {
                destroy_source_slot_locked(fi);
                return false;
            }
        }

        src_w_[fi] = w;
        src_h_[fi] = h;
        return true;
    }

    bool ensure_shader_out_image_locked(uint32_t w, uint32_t h) {
        if (shader_out_img_ && shader_out_view_ && shader_out_w_ == w && shader_out_h_ == h) return true;
        vk_.deviceWaitIdle(device_);
        if (shader_out_view_ && vk_.destroyImageView) { vk_.destroyImageView(device_, shader_out_view_, nullptr); shader_out_view_ = VK_NULL_HANDLE; }
        if (shader_out_img_) { vk_.destroyImage(device_, shader_out_img_, nullptr); shader_out_img_ = VK_NULL_HANDLE; }
        if (shader_out_mem_) { vk_.freeMemory(device_, shader_out_mem_, nullptr); shader_out_mem_ = VK_NULL_HANDLE; }
        shader_out_w_ = shader_out_h_ = 0;

        VkImageCreateInfo ici{};
        ici.sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO;
        ici.imageType = VK_IMAGE_TYPE_2D;
        ici.format = VK_FORMAT_R8G8B8A8_UNORM;
        ici.extent = { w, h, 1 };
        ici.mipLevels = 1;
        ici.arrayLayers = 1;
        ici.samples = VK_SAMPLE_COUNT_1_BIT;
        ici.tiling = VK_IMAGE_TILING_OPTIMAL;
        ici.usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
        ici.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        if (vk_.createImage(device_, &ici, nullptr, &shader_out_img_) != VK_SUCCESS) return false;

        VkMemoryRequirements req{};
        vk_.getImageMemoryRequirements(device_, shader_out_img_, &req);
        uint32_t memType = find_mem_type(req.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        if (memType == UINT32_MAX) {
            vk_.destroyImage(device_, shader_out_img_, nullptr);
            shader_out_img_ = VK_NULL_HANDLE;
            return false;
        }
        VkMemoryAllocateInfo ai{ VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, nullptr, req.size, memType };
        if (vk_.allocateMemory(device_, &ai, nullptr, &shader_out_mem_) != VK_SUCCESS ||
            vk_.bindImageMemory(device_, shader_out_img_, shader_out_mem_, 0) != VK_SUCCESS) {
            vk_.destroyImage(device_, shader_out_img_, nullptr);
            shader_out_img_ = VK_NULL_HANDLE;
            if (shader_out_mem_) { vk_.freeMemory(device_, shader_out_mem_, nullptr); shader_out_mem_ = VK_NULL_HANDLE; }
            return false;
        }
        if (vk_.createImageView) {
            VkImageViewCreateInfo ivci{};
            ivci.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
            ivci.image = shader_out_img_;
            ivci.viewType = VK_IMAGE_VIEW_TYPE_2D;
            ivci.format = VK_FORMAT_R8G8B8A8_UNORM;
            ivci.subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 };
            if (vk_.createImageView(device_, &ivci, nullptr, &shader_out_view_) != VK_SUCCESS) {
                vk_.destroyImage(device_, shader_out_img_, nullptr);
                shader_out_img_ = VK_NULL_HANDLE;
                vk_.freeMemory(device_, shader_out_mem_, nullptr);
                shader_out_mem_ = VK_NULL_HANDLE;
                return false;
            }
        }
        shader_out_w_ = w;
        shader_out_h_ = h;
        return true;
    }

    void destroy_source_slot_locked(int fi) {
        if (mapped_ptr_[fi] && staging_mem_[fi] && vk_.unmapMemory) {
            vk_.unmapMemory(device_, staging_mem_[fi]);
            mapped_ptr_[fi] = nullptr;
        }
        if (src_view_[fi] && vk_.destroyImageView) { vk_.destroyImageView(device_, src_view_[fi], nullptr); src_view_[fi] = VK_NULL_HANDLE; }
        if (src_img_[fi]) { vk_.destroyImage(device_, src_img_[fi], nullptr); src_img_[fi] = VK_NULL_HANDLE; }
        if (src_mem_[fi]) { vk_.freeMemory(device_, src_mem_[fi], nullptr); src_mem_[fi] = VK_NULL_HANDLE; }
        if (staging_buf_[fi]) { vk_.destroyBuffer(device_, staging_buf_[fi], nullptr); staging_buf_[fi] = VK_NULL_HANDLE; }
        if (staging_mem_[fi]) { vk_.freeMemory(device_, staging_mem_[fi], nullptr); staging_mem_[fi] = VK_NULL_HANDLE; }
        src_w_[fi] = src_h_[fi] = 0;
    }

    void destroy_source_locked() {
        for (int f = 0; f < kMaxFramesInFlight; ++f) {
            destroy_source_slot_locked(f);
        }
    }

    void destroy_locked() {
        ready_ = false;
        need_recreate_ = false;
        consecutive_timeouts_ = 0;
        consecutive_recreate_fails_ = 0;
        if (device_) {
            vk_.deviceWaitIdle(device_);
            librashader_reset_vk();
            destroy_present_pipeline_locked();
            destroy_gpu_postprocess_locked();
            save_and_destroy_pipeline_cache_locked();
            destroy_source_locked();
            if (shader_out_view_ && vk_.destroyImageView) { vk_.destroyImageView(device_, shader_out_view_, nullptr); shader_out_view_ = VK_NULL_HANDLE; }
            if (shader_out_img_) { vk_.destroyImage(device_, shader_out_img_, nullptr); shader_out_img_ = VK_NULL_HANDLE; }
            if (shader_out_mem_) { vk_.freeMemory(device_, shader_out_mem_, nullptr); shader_out_mem_ = VK_NULL_HANDLE; }
            shader_out_w_ = shader_out_h_ = 0;
            for (int f = 0; f < kMaxFramesInFlight; ++f) {
                if (in_flight_fence_[f]) { vk_.destroyFence(device_, in_flight_fence_[f], nullptr); in_flight_fence_[f] = VK_NULL_HANDLE; }
                if (img_avail_sem_[f]) { vk_.destroySemaphore(device_, img_avail_sem_[f], nullptr); img_avail_sem_[f] = VK_NULL_HANDLE; }
                cmd_buf_[f] = VK_NULL_HANDLE;
            }
            cur_frame_ = 0;
            for (VkSemaphore s : render_done_sems_) {
                if (s) vk_.destroySemaphore(device_, s, nullptr);
            }
            render_done_sems_.clear();
            if (cmd_pool_) { vk_.destroyCommandPool(device_, cmd_pool_, nullptr); cmd_pool_ = VK_NULL_HANDLE; }
            if (swapchain_) { vk_.destroySwapchainKHR(device_, swapchain_, nullptr); swapchain_ = VK_NULL_HANDLE; }
            vk_.destroyDevice(device_, nullptr);
            device_ = VK_NULL_HANDLE;
        }
        if (surface_ && instance_) { vk_.destroySurfaceKHR(instance_, surface_, nullptr); surface_ = VK_NULL_HANDLE; }
        if (instance_) { vk_.destroyInstance(instance_, nullptr); instance_ = VK_NULL_HANDLE; }
        if (window_) { ANativeWindow_release(window_); window_ = nullptr; }
        safe_close_vk_lib(vk_.lib, vk_.using_custom_driver);
        swap_images_.clear();
        last_uploaded_seq_ = 0;
        pp_prev_valid_ = false;
        fsr3_history_valid_ = false;
        fsr3_frame_idx_ = 0;
        mailbox_supported_ = false;
        immediate_supported_ = false;
        swapchain_present_mode_ = VK_PRESENT_MODE_FIFO_KHR;
    }

    static constexpr int kMaxFramesInFlight = 3;

    std::mutex mu_;
    VkFuncs vk_{};
    ANativeWindow* window_ = nullptr;
    VkInstance instance_ = VK_NULL_HANDLE;
    VkSurfaceKHR surface_ = VK_NULL_HANDLE;
    VkPhysicalDevice phys_ = VK_NULL_HANDLE;
    VkPhysicalDeviceMemoryProperties mem_props_{};
    VkDevice device_ = VK_NULL_HANDLE;
    VkQueue queue_ = VK_NULL_HANDLE;
    uint32_t queue_family_ = UINT32_MAX;
    VkSwapchainKHR swapchain_ = VK_NULL_HANDLE;
    VkFormat swap_format_ = VK_FORMAT_R8G8B8A8_UNORM;
    VkExtent2D swap_extent_{};
    int surface_w_ = 0;
    int surface_h_ = 0;
    std::vector<VkImage> swap_images_;
    std::vector<VkImageView> swap_views_;
    std::vector<VkFramebuffer> swap_framebuffers_;
    bool present_ready_ = false;
    VkFormat present_format_ = VK_FORMAT_UNDEFINED;
    VkSampler present_nearest_sampler_ = VK_NULL_HANDLE;
    VkSampler present_linear_sampler_ = VK_NULL_HANDLE;
    VkRenderPass present_render_pass_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout present_ds_layout_ = VK_NULL_HANDLE;
    VkPipelineLayout present_pipe_layout_ = VK_NULL_HANDLE;
    VkDescriptorPool present_desc_pool_ = VK_NULL_HANDLE;
    VkDescriptorSet present_ds_[kMaxFramesInFlight] = {};
    VkShaderModule present_mod_vert_ = VK_NULL_HANDLE;
    VkShaderModule present_mod_frag_ = VK_NULL_HANDLE;
    VkPipeline present_pipe_ = VK_NULL_HANDLE;
    VkCommandPool cmd_pool_ = VK_NULL_HANDLE;
    VkCommandBuffer cmd_buf_[kMaxFramesInFlight] = {};
    VkSemaphore img_avail_sem_[kMaxFramesInFlight] = {};
    std::vector<VkSemaphore> render_done_sems_;
    VkFence in_flight_fence_[kMaxFramesInFlight] = {};
    int cur_frame_ = 0;

    VkBuffer staging_buf_[kMaxFramesInFlight] = {};
    VkDeviceMemory staging_mem_[kMaxFramesInFlight] = {};
    void* mapped_ptr_[kMaxFramesInFlight] = {};
    VkImage src_img_[kMaxFramesInFlight] = {};
    VkDeviceMemory src_mem_[kMaxFramesInFlight] = {};
    VkImageView src_view_[kMaxFramesInFlight] = {};
    uint32_t src_w_[kMaxFramesInFlight] = {};
    uint32_t src_h_[kMaxFramesInFlight] = {};

    VkImage shader_out_img_ = VK_NULL_HANDLE;
    VkImageView shader_out_view_ = VK_NULL_HANDLE;
    VkDeviceMemory shader_out_mem_ = VK_NULL_HANDLE;
    uint32_t shader_out_w_ = 0, shader_out_h_ = 0;

    // GPU SPIR-V postprocess resources
    std::string pipeline_cache_path_;
    VkPipelineCache pipeline_cache_ = VK_NULL_HANDLE;
    bool pp_gpu_ready_ = false;
    VkSampler nearest_sampler_ = VK_NULL_HANDLE;
    VkSampler linear_sampler_ = VK_NULL_HANDLE;
    VkRenderPass pp_render_pass_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout ds_layout_1_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout ds_layout_3_ = VK_NULL_HANDLE;
    VkPipelineLayout pipe_layout_1_ = VK_NULL_HANDLE;
    VkPipelineLayout pipe_layout_3_ = VK_NULL_HANDLE;
    VkDescriptorPool pp_desc_pool_ = VK_NULL_HANDLE;
    VkDescriptorSet ds_fg_[kMaxFramesInFlight] = {};
    VkDescriptorSet ds_easu_[kMaxFramesInFlight] = {};
    VkDescriptorSet ds_temporal_[kMaxFramesInFlight] = {};
    VkDescriptorSet ds_rcas_[kMaxFramesInFlight] = {};
    VkDescriptorSet ds_3d_[kMaxFramesInFlight] = {};
    VkShaderModule mod_quad_ = VK_NULL_HANDLE;
    VkShaderModule mod_fg_ = VK_NULL_HANDLE;
    VkShaderModule mod_easu_ = VK_NULL_HANDLE;
    VkShaderModule mod_temporal_ = VK_NULL_HANDLE;
    VkShaderModule mod_rcas_ = VK_NULL_HANDLE;
    VkShaderModule mod_3d_ = VK_NULL_HANDLE;
    VkPipeline pipe_fg_ = VK_NULL_HANDLE;
    VkPipeline pipe_easu_ = VK_NULL_HANDLE;
    VkPipeline pipe_temporal_ = VK_NULL_HANDLE;
    VkPipeline pipe_rcas_ = VK_NULL_HANDLE;
    VkPipeline pipe_3d_ = VK_NULL_HANDLE;

    OffscreenTarget pp_prev_{};
    OffscreenTarget pp_fg_{};
    OffscreenTarget pp_stage_{};
    OffscreenTarget pp_history_{};
    OffscreenTarget pp_rcas_{};
    OffscreenTarget pp_3d_{};

    bool pp_prev_valid_ = false;
    uint64_t last_uploaded_seq_ = 0;
    bool fsr3_history_valid_ = false;
    int fsr3_frame_idx_ = 0;

    bool mailbox_supported_ = false;
    bool immediate_supported_ = false;
    bool swapchain_ff_active_ = false;
    VkPresentModeKHR swapchain_present_mode_ = VK_PRESENT_MODE_FIFO_KHR;

    bool ready_ = false;
    bool need_recreate_ = false;
    int consecutive_timeouts_ = 0;
    int consecutive_recreate_fails_ = 0;
    bool probed_once_ = false;
    bool probe_ok_ = false;
    uint32_t vendor_id_ = 0;
    std::string device_name_;
    std::string device_api_ver_;
    std::string instance_api_ver_;
    std::string driver_info_;
    int cfg_mode_ = 0;
    std::string cfg_driver_path_;
    std::string cfg_hook_dir_;
    std::string cfg_tmp_dir_;
};

static VulkanRenderer g_vk;

} // namespace

bool vk_configure_driver(int mode, const std::string& driver_path,
                         const std::string& hook_dir, const std::string& tmp_dir) {
    return g_vk.configure_driver(mode, driver_path, hook_dir, tmp_dir);
}

void vk_set_pipeline_cache_file(const std::string& path) {
    g_vk.set_pipeline_cache_file(path);
}

bool vk_probe_full_info(uint32_t& out_vendor_id,
                        std::string& out_device_name,
                        std::string& out_device_api_ver,
                        std::string& out_instance_api_ver,
                        std::string& out_driver_info) {
    return g_vk.probe_full_info(out_vendor_id, out_device_name, out_device_api_ver, out_instance_api_ver, out_driver_info);
}

bool vk_probe_info(std::string& out_device_name, std::string& out_device_api_ver, std::string& out_instance_api_ver) {
    return g_vk.probe_info(out_device_name, out_device_api_ver, out_instance_api_ver);
}

bool vk_probe_support(std::string& device_name) {
    std::string dev_ver, inst_ver;
    return vk_probe_info(device_name, dev_ver, inst_ver);
}

bool vk_supports_custom_driver() {
#if defined(STORM_ENABLE_ADRENOTOOLS) && defined(__aarch64__)
    return android_get_device_api_level() >= 28;
#else
    return false;
#endif
}

void vk_set_adreno_turbo(bool enabled) {
#if defined(STORM_ENABLE_ADRENOTOOLS) && defined(__aarch64__)
    adrenotools_set_turbo(enabled);
#else
    (void)enabled;
#endif
}

bool vk_init(ANativeWindow* window, const std::string& custom_driver_path,
             const std::string& native_lib_dir, const std::string& tmp_dir) {
    return g_vk.init(window, custom_driver_path, native_lib_dir, tmp_dir);
}

void vk_resize(int w, int h) { g_vk.resize(w, h); }

bool vk_render(const uint32_t* rgba, int w, int h, int vp_x, int vp_y, int vp_w, int vp_h, bool linear_filter) {
    return g_vk.render(rgba, w, h, vp_x, vp_y, vp_w, vp_h, linear_filter);
}

void vk_destroy() { g_vk.destroy(); }
bool vk_get_extent(int& out_w, int& out_h) { return g_vk.get_extent(out_w, out_h); }
std::string vk_device_name() { return g_vk.device_name(); }

} // namespace storm

#endif // ANDROID
