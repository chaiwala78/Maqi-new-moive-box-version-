#include <jni.h>

#include <atomic>
#include <cctype>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>

namespace {

// Masked production APK signing cert SHA-256 (32 bytes, verified in constant time)
static const uint8_t kMaskedCertDigest[32] = {
    0x68, 0x71, 0xE6, 0xB6, 0x58, 0x72, 0xCF, 0x17,
    0x47, 0x2C, 0xF8, 0x3A, 0x00, 0x3E, 0xC2, 0x2A,
    0x97, 0x4B, 0xA3, 0x43, 0x56, 0x65, 0xA4, 0xDC,
    0xE2, 0x11, 0x94, 0x63, 0xA0, 0x31, 0xAB, 0xBB
};

// Masked MaQi vault key seeds (decoded strictly onto stack and wiped after JNI copy)
static const uint8_t kMaskedMbSeed[25] = {
    0x10, 0x08, 0x20, 0xEC, 0xE2, 0xDC, 0xAB, 0xBA,
    0x8B, 0xA8, 0x34, 0x39, 0x09, 0x3E, 0x5F, 0x06,
    0x42, 0x42, 0x94, 0x5C, 0x62, 0x68, 0x71, 0x73,
    0x3B
};

static const uint8_t kMaskedEdgeSalt[27] = {
    0x8E, 0x84, 0x5E, 0x5C, 0x7C, 0x2B, 0x36, 0xD8,
    0xEF, 0x91, 0xE0, 0x23, 0x51, 0x52, 0x52, 0x99,
    0xA4, 0xC0, 0xD0, 0xDE, 0xC6, 0xA4, 0xA8, 0x14,
    0x3B, 0x53, 0x39
};

static const uint8_t kMaskedCastleMobSuffix[6] = {
    0xC5, 0x8E, 0xF3, 0xA4, 0xBB, 0x65
};

static const uint8_t kMaskedCastleTvSuffix[6] = {
    0x3C, 0x43, 0xE9, 0xFE, 0xFE, 0x49
};

// Masked runtime probe paths and hook library markers
static const uint8_t kProcStatus[17] = {
    0x56, 0xF1, 0xEF, 0xDA, 0xD2, 0xB6, 0x9E, 0x80,
    0xB5, 0xB7, 0x92, 0x36, 0x35, 0x18, 0x39, 0x20, 0x4A
};
static const uint8_t kProcMaps[15] = {
    0x56, 0xF1, 0xEF, 0xDA, 0xD2, 0xB6, 0x9E, 0x80,
    0xB5, 0xB7, 0x92, 0x28, 0x20, 0x09, 0x3E
};
static const uint8_t kTracerKey[10] = {
    0x2D, 0xF3, 0xFC, 0xD6, 0xD4, 0xEB, 0xBD, 0x8C, 0xBD, 0xEB
};
static const uint8_t kTokFridaAgent[11] = {
    0x1F, 0xF3, 0xF4, 0xD1, 0xD0, 0xB4, 0x8C, 0x82, 0xBC, 0xBF, 0xC9
};
static const uint8_t kTokFridaGadget[12] = {
    0x1F, 0xF3, 0xF4, 0xD1, 0xD0, 0xB4, 0x8A, 0x84, 0xBD, 0xB6, 0xD8, 0x31
};
static const uint8_t kTokLibXposed[9] = {
    0x15, 0xE8, 0xFF, 0xCD, 0xC1, 0xF6, 0x9E, 0x80, 0xBD
};
static const uint8_t kTokLibSubstrate[12] = {
    0x15, 0xE8, 0xFF, 0xC6, 0xC4, 0xFB, 0x9E, 0x91, 0xAB, 0xB0, 0xC9, 0x20
};
static const uint8_t kTokLibLspd[7] = {
    0x15, 0xE8, 0xFF, 0xD9, 0xC2, 0xE9, 0x89
};
static const uint8_t kTokEdXposed[8] = {
    0x1C, 0xE5, 0xE5, 0xC5, 0xDE, 0xEA, 0x88, 0x81
};

std::atomic<int> gPoisonFlags{0};

constexpr int kFlagBadCert = 0x01;
constexpr int kFlagTracer = 0x02;
constexpr int kFlagHookLib = 0x04;

inline void wipeBuffer(volatile uint8_t* buf, size_t len) {
    for (size_t i = 0; i < len; ++i) {
        buf[i] = 0;
    }
}

inline uint8_t unmaskByte(uint8_t val, size_t idx, uint8_t k0, uint8_t step) {
    const uint8_t mix = static_cast<uint8_t>((idx * 7U) & 0xFFU);
    const uint8_t key = static_cast<uint8_t>((k0 + idx * step) & 0xFFU);
    return static_cast<uint8_t>((val ^ mix) ^ key);
}

template <size_t N>
inline void decodeString(const uint8_t (&src)[N], uint8_t k0, uint8_t step, char (&dst)[N + 1]) {
    for (size_t i = 0; i < N; ++i) {
        dst[i] = static_cast<char>(unmaskByte(src[i], i, k0, step));
    }
    dst[N] = '\0';
}

bool verifyCertConstantTime(const uint8_t* digest, jsize len) {
    if (digest == nullptr || len != 32) {
        return false;
    }
    volatile uint8_t diff = 0;
    for (size_t i = 0; i < 32; ++i) {
        const uint8_t expected = unmaskByte(kMaskedCertDigest[i], i, 0xA7, 29);
        diff = static_cast<uint8_t>(diff | static_cast<uint8_t>(digest[i] ^ expected));
    }
    return diff == 0;
}

bool checkTracerPid() {
    char path[sizeof(kProcStatus) + 1];
    char key[sizeof(kTracerKey) + 1];
    decodeString(kProcStatus, 0x79, 13, path);
    decodeString(kTracerKey, 0x79, 13, key);

    FILE* fp = std::fopen(path, "r");
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(path), sizeof(path));
    if (!fp) {
        wipeBuffer(reinterpret_cast<volatile uint8_t*>(key), sizeof(key));
        return false;
    }

    bool traced = false;
    char line[256];
    const size_t keyLen = std::strlen(key);
    while (std::fgets(line, sizeof(line), fp)) {
        if (std::strncmp(line, key, keyLen) == 0) {
            const char* p = line + keyLen;
            while (*p == ' ' || *p == '\t') {
                ++p;
            }
            if (std::atoi(p) > 0) {
                traced = true;
            }
            break;
        }
    }
    std::fclose(fp);
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(key), sizeof(key));
    return traced;
}

bool checkHookLibraries() {
    char mapsPath[sizeof(kProcMaps) + 1];
    decodeString(kProcMaps, 0x79, 13, mapsPath);

    FILE* fp = std::fopen(mapsPath, "r");
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(mapsPath), sizeof(mapsPath));
    if (!fp) {
        return false;
    }

    char t1[sizeof(kTokFridaAgent) + 1];
    char t2[sizeof(kTokFridaGadget) + 1];
    char t3[sizeof(kTokLibXposed) + 1];
    char t4[sizeof(kTokLibSubstrate) + 1];
    char t5[sizeof(kTokLibLspd) + 1];
    char t6[sizeof(kTokEdXposed) + 1];
    decodeString(kTokFridaAgent, 0x79, 13, t1);
    decodeString(kTokFridaGadget, 0x79, 13, t2);
    decodeString(kTokLibXposed, 0x79, 13, t3);
    decodeString(kTokLibSubstrate, 0x79, 13, t4);
    decodeString(kTokLibLspd, 0x79, 13, t5);
    decodeString(kTokEdXposed, 0x79, 13, t6);

    bool detected = false;
    char line[512];
    while (std::fgets(line, sizeof(line), fp)) {
        for (size_t i = 0; line[i] != '\0'; ++i) {
            line[i] = static_cast<char>(std::tolower(static_cast<unsigned char>(line[i])));
        }
        if (std::strstr(line, t1) || std::strstr(line, t2) ||
            std::strstr(line, t3) || std::strstr(line, t4) ||
            std::strstr(line, t5) || std::strstr(line, t6)) {
            detected = true;
            break;
        }
    }
    std::fclose(fp);

    wipeBuffer(reinterpret_cast<volatile uint8_t*>(t1), sizeof(t1));
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(t2), sizeof(t2));
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(t3), sizeof(t3));
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(t4), sizeof(t4));
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(t5), sizeof(t5));
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(t6), sizeof(t6));
    return detected;
}

jint nativeVerifyIntegrity(
    JNIEnv* env,
    jclass /*clazz*/,
    jbyteArray certSha256,
    jboolean enforceCertAndDebug
) {
    int flags = 0;

    if (enforceCertAndDebug == JNI_TRUE) {
        bool certOk = false;
        if (certSha256 != nullptr) {
            const jsize len = env->GetArrayLength(certSha256);
            if (len == 32) {
                uint8_t buf[32];
                env->GetByteArrayRegion(certSha256, 0, 32, reinterpret_cast<jbyte*>(buf));
                certOk = verifyCertConstantTime(buf, len);
                wipeBuffer(buf, sizeof(buf));
            }
        }
        if (!certOk) {
            flags |= kFlagBadCert;
        }
        if (checkTracerPid()) {
            flags |= kFlagTracer;
        }
        if (checkHookLibraries()) {
            flags |= kFlagHookLib;
        }
    }

    gPoisonFlags.store(flags, std::memory_order_relaxed);
    return static_cast<jint>(flags);
}

jint nativeGetRuntimeBaseMask(JNIEnv* /*env*/, jclass /*clazz*/) {
    // Non-literal derivation of 0x5A (90): ((0x1F * 3) ^ 0x07)
    const int base = ((0x1F * 3) ^ 0x07) & 0xFF;
    const int poison = gPoisonFlags.load(std::memory_order_relaxed);
    if (poison == 0) {
        return static_cast<jint>(base);
    }
    return static_cast<jint>((base ^ (0x1D + (poison & 0x3F))) & 0xFF);
}

template <size_t N>
jstring decodeVaultSeedToJString(JNIEnv* env, const uint8_t (&src)[N], uint8_t k0, uint8_t step) {
    char out[N + 1];
    const int poison = gPoisonFlags.load(std::memory_order_relaxed);
    const uint8_t drift = poison == 0 ? 0 : static_cast<uint8_t>((poison * 13 + 0x29) & 0x7F);
    for (size_t i = 0; i < N; ++i) {
        const uint8_t ch = unmaskByte(src[i], i, k0, step);
        out[i] = static_cast<char>(poison == 0 ? ch : (ch ^ drift));
    }
    out[N] = '\0';
    jstring result = env->NewStringUTF(out);
    wipeBuffer(reinterpret_cast<volatile uint8_t*>(out), sizeof(out));
    return result;
}

jstring nativeGetMbVaultSeed(JNIEnv* env, jclass /*clazz*/) {
    return decodeVaultSeedToJString(env, kMaskedMbSeed, 0x5D, 17);
}

jstring nativeGetEdgeVaultSalt(JNIEnv* env, jclass /*clazz*/) {
    return decodeVaultSeedToJString(env, kMaskedEdgeSalt, 0xC3, 31);
}

jstring nativeGetCastleMobSuffix(JNIEnv* env, jclass /*clazz*/) {
    return decodeVaultSeedToJString(env, kMaskedCastleMobSuffix, 0x91, 23);
}

jstring nativeGetCastleTvSuffix(JNIEnv* env, jclass /*clazz*/) {
    return decodeVaultSeedToJString(env, kMaskedCastleTvSuffix, 0x4B, 37);
}

static const JNINativeMethod kMethods[] = {
    {"nativeVerifyIntegrity", "([BZ)I", reinterpret_cast<void*>(nativeVerifyIntegrity)},
    {"nativeGetRuntimeBaseMask", "()I", reinterpret_cast<void*>(nativeGetRuntimeBaseMask)},
    {"nativeGetMbVaultSeed", "()Ljava/lang/String;", reinterpret_cast<void*>(nativeGetMbVaultSeed)},
    {"nativeGetEdgeVaultSalt", "()Ljava/lang/String;", reinterpret_cast<void*>(nativeGetEdgeVaultSalt)},
    {"nativeGetCastleMobSuffix", "()Ljava/lang/String;", reinterpret_cast<void*>(nativeGetCastleMobSuffix)},
    {"nativeGetCastleTvSuffix", "()Ljava/lang/String;", reinterpret_cast<void*>(nativeGetCastleTvSuffix)},
};

} // namespace

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* /*reserved*/) {
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK || env == nullptr) {
        return JNI_ERR;
    }
    jclass cls = env->FindClass("com/example/data/security/MaQiNativeGuard");
    if (cls == nullptr) {
        return JNI_ERR;
    }
    const jint reg = env->RegisterNatives(
        cls,
        kMethods,
        static_cast<jint>(sizeof(kMethods) / sizeof(kMethods[0]))
    );
    env->DeleteLocalRef(cls);
    if (reg != JNI_OK) {
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}
