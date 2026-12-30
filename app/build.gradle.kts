import java.util.Properties
import java.io.FileInputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
}

val appVersionCode = 9
val appVersionName = "1.6"

android {
  namespace = "com.example"
  compileSdk = 35
  ndkVersion = "27.2.12479018"

  defaultConfig {
    applicationId = "com.maqi.app"
    minSdk = 24
    targetSdk = 35
    versionCode = appVersionCode
    versionName = appVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    multiDexEnabled = true
    multiDexKeepProguard = file("multidex-config.pro")
    // Required by Firebase Crashlytics SDK when Crashlytics Gradle plugin is not applied
    resValue("string", "com_google_firebase_crashlytics_mapping_file_id", "maqi-v${appVersionCode}-${appVersionName.replace(".", "-")}-f2c36")

  }

  signingConfigs {
    create("release") {
      val keystorePropsFile = rootProject.file("keystore.properties")
      val keystoreProps = Properties()
      if (keystorePropsFile.exists()) {
        FileInputStream(keystorePropsFile).use { keystoreProps.load(it) }
      }
      val prodFallback = file("${rootDir}/public/assets/aistudio/maqi-production.jks_b7758d1e.txt")
      val keystorePath = keystoreProps.getProperty("storeFile")
        ?: System.getenv("KEYSTORE_PATH")
        ?: if (prodFallback.exists()) prodFallback.absolutePath else "${rootDir}/maqi-release.jks"
      storeFile = file(keystorePath)
      storePassword = keystoreProps.getProperty("storePassword") ?: System.getenv("STORE_PASSWORD")
      keyAlias = keystoreProps.getProperty("keyAlias") ?: System.getenv("KEY_ALIAS") ?: "maqi"
      keyPassword = keystoreProps.getProperty("keyPassword") ?: System.getenv("KEY_PASSWORD")
      enableV1Signing = true
      enableV2Signing = true
      enableV3Signing = true
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
      enableV1Signing = true
      enableV2Signing = true
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      val keystorePropsFile = rootProject.file("keystore.properties")
      val hasEnvCreds = !System.getenv("STORE_PASSWORD").isNullOrBlank() &&
        !System.getenv("KEY_PASSWORD").isNullOrBlank()
      if (keystorePropsFile.exists() || hasEnvCreds) {
        signingConfig = signingConfigs.getByName("release")
      } else {
        signingConfig = signingConfigs.getByName("debugConfig")
      }
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
    resValues = true
  }
  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }
  lint {
    abortOnError = false
    checkReleaseBuilds = false
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.auth)
  implementation(libs.firebase.database)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.config)
  implementation(libs.firebase.messaging)
  implementation(libs.firebase.crashlytics)
  implementation(libs.firebase.analytics)
  implementation(libs.firebase.perf)
  implementation(libs.firebase.appcheck.playintegrity)
  debugImplementation(libs.firebase.appcheck.debug)
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(files("libs/material-icons-slim.jar"))
  // implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  // implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.lottie.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor) // Unused; removed for APK size optimization
  // implementation(libs.moshi.kotlin) // Removed: all DTOs use moshi-kotlin-codegen; removes kotlin-reflect so R8 obfuscates class names
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation("com.google.zxing:core:3.5.3")
  // implementation(libs.play.services.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services.auth)
  implementation(libs.googleid)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.exoplayer.dash)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  // debugImplementation(libs.androidx.compose.ui.test.manifest)
  // debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}

val rootDirFile = project.rootDir
val projectDirFile = project.projectDir

tasks.register("copyApkOutputs") {
  val rD = rootDirFile
  val pD = projectDirFile
  doLast {
    val bOutputsDir = File(rD, ".build-outputs")
    val sApkFile = File(pD, "build/outputs/apk/debug/app-debug.apk")
    bOutputsDir.mkdirs()
    if (sApkFile.exists()) {
      val apkDest = File(bOutputsDir, "app-debug.apk")
      sApkFile.copyTo(apkDest, overwrite = true)
      println("SUCCESS: Debug APK synced to .build-outputs/app-debug.apk (${String.format("%.2f", apkDest.length() / 1048576.0)} MB)")
    }
  }
}

tasks.register("packageCompactDebugApk") {
  dependsOn("assembleDebug")
  val rD = rootDirFile
  val pD = projectDirFile
  val runtimeJars = configurations.named("debugRuntimeClasspath").map { cfg ->
    cfg.incoming.artifactView {
      attributes {
        attribute(Attribute.of("artifactType", String::class.java), "android-classes-jar")
      }
    }.files.files.map { it.absolutePath }
  }
  doLast {
    val sdkRoot = System.getenv("ANDROID_SDK_ROOT")
      ?: System.getenv("ANDROID_HOME")
      ?: "/opt/android/sdk"
    val buildToolsDir = File(sdkRoot, "build-tools").listFiles()
      ?.filter { it.isDirectory }
      ?.maxByOrNull { it.name }
      ?: error("Android build-tools not found under $sdkRoot/build-tools")
    val androidJar = File(sdkRoot, "platforms/android-35/android.jar")
    val srcApk = File(pD, "build/outputs/apk/debug/app-debug.apk")
    require(srcApk.exists()) { "Debug APK not found at ${srcApk.absolutePath}" }

    val aDownloadDir = File(rD, "APK_DOWNLOAD").apply { mkdirs() }
    val outApk = File(aDownloadDir, "MaQi-Debug.apk")
    val tmpDir = File(pD, "build/tmp/compactDebugApk").apply {
      deleteRecursively()
      mkdirs()
    }
    val dexOutDir = File(tmpDir, "dex").apply { mkdirs() }
    val classesJar = File(tmpDir, "app-classes.jar")

    val classRoots = listOf(
      File(pD, "build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
      File(pD, "build/intermediates/javac/debug/compileDebugJavaWithJavac/classes")
    ).filter { it.exists() }

    ZipOutputStream(classesJar.outputStream().buffered()).use { zos ->
      val seen = HashSet<String>()
      classRoots.forEach { root ->
        root.walkTopDown().filter { it.isFile && it.extension == "class" }.forEach { f ->
          val rel = f.relativeTo(root).invariantSeparatorsPath
          if (seen.add(rel)) {
            zos.putNextEntry(ZipEntry(rel))
            f.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()
          }
        }
      }
    }

    val rJar = File(pD, "build/intermediates/compile_and_runtime_r_class_jar/debug/processDebugResources/R.jar")
    val d8Inputs = mutableListOf(classesJar.absolutePath)
    if (rJar.exists()) d8Inputs.add(rJar.absolutePath)
    d8Inputs.addAll(runtimeJars.get().filter { File(it).exists() })

    val argFile = File(tmpDir, "d8.args")
    argFile.writeText(
      (listOf(
        "--release",
        "--min-api", "24",
        "--lib", androidJar.absolutePath,
        "--output", dexOutDir.absolutePath
      ) + d8Inputs).joinToString("\n")
    )

    val d8Cmd = listOf(File(buildToolsDir, "d8").absolutePath, "@${argFile.absolutePath}")
    val d8Proc = ProcessBuilder(d8Cmd).inheritIO().start()
    check(d8Proc.waitFor() == 0) { "d8 --release failed" }

    val unalignedApk = File(tmpDir, "unaligned.apk")
    val alignedApk = File(tmpDir, "aligned.apk")

    ZipFile(srcApk).use { zin ->
      ZipOutputStream(unalignedApk.outputStream().buffered()).use { zout ->
        zout.setLevel(Deflater.BEST_COMPRESSION)
        val entries = zin.entries()
        while (entries.hasMoreElements()) {
          val e = entries.nextElement()
          val name = e.name
          if (name.startsWith("META-INF/") && (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA") || name == "META-INF/MANIFEST.MF")) {
            continue
          }
          if (name.endsWith(".dex") && !name.contains("/")) {
            continue
          }
          val bytes = zin.getInputStream(e).readBytes()
          val outEntry = ZipEntry(name)
          if (e.method == ZipEntry.STORED) {
            outEntry.method = ZipEntry.STORED
            outEntry.size = bytes.size.toLong()
            outEntry.compressedSize = bytes.size.toLong()
            val crc = CRC32().apply { update(bytes) }
            outEntry.crc = crc.value
          } else {
            outEntry.method = ZipEntry.DEFLATED
          }
          zout.putNextEntry(outEntry)
          zout.write(bytes)
          zout.closeEntry()
        }
        dexOutDir.listFiles()?.filter { it.extension == "dex" }?.sortedBy { it.name }?.forEach { dexFile ->
          val outEntry = ZipEntry(dexFile.name).apply {
            method = ZipEntry.DEFLATED
          }
          zout.putNextEntry(outEntry)
          dexFile.inputStream().use { it.copyTo(zout) }
          zout.closeEntry()
        }
      }
    }

    val alignProc = ProcessBuilder(
      File(buildToolsDir, "zipalign").absolutePath, "-f", "-p", "4",
      unalignedApk.absolutePath, alignedApk.absolutePath
    ).inheritIO().start()
    check(alignProc.waitFor() == 0) { "zipalign failed" }

    val signProc = ProcessBuilder(
      File(buildToolsDir, "apksigner").absolutePath, "sign",
      "--ks", File(rD, "debug.keystore").absolutePath,
      "--ks-pass", "pass:android",
      "--key-pass", "pass:android",
      "--ks-key-alias", "androiddebugkey",
      "--v1-signing-enabled", "true",
      "--v2-signing-enabled", "true",
      "--v4-signing-enabled", "false",
      "--out", outApk.absolutePath,
      alignedApk.absolutePath
    ).inheritIO().start()
    check(signProc.waitFor() == 0) { "apksigner failed" }

    outApk.setReadable(true, false)
    File(aDownloadDir, "MaQi-Debug.apk.idsig").delete()
    tmpDir.deleteRecursively()
    println("SUCCESS: Compact Debug APK built at APK_DOWNLOAD/MaQi-Debug.apk (${String.format("%.2f", outApk.length() / 1048576.0)} MB)")
  }
}

tasks.register("copyReleaseApkOutputs") {
  val rD = rootDirFile
  val pD = projectDirFile
  val vNameStr = appVersionName
  doLast {
    val bOutputsDir = File(rD, ".build-outputs")
    val aDownloadDir = File(rD, "APK_DOWNLOAD")
    val releaseDir = File(pD, "build/outputs/apk/release")
    val sApkFile = File(releaseDir, "app-release.apk").let { if (it.exists()) it else File(releaseDir, "app-release-unsigned.apk") }
    
    bOutputsDir.mkdirs()
    aDownloadDir.mkdirs()
    
    if (sApkFile.exists()) {
      val finalApkName = "MaQi-Release.apk"
      val finalDest = File(aDownloadDir, finalApkName)
      val versionedRelease = File(aDownloadDir, "MaQi-v$vNameStr-Release.apk")
      val bOutputsDest = File(bOutputsDir, "maqi-release.apk")
      val bOutputsDest2 = File(bOutputsDir, "app-release.apk")
      
      sApkFile.copyTo(finalDest, overwrite = true)
      finalDest.setReadable(true, false)
      sApkFile.copyTo(versionedRelease, overwrite = true)
      versionedRelease.setReadable(true, false)
      sApkFile.copyTo(bOutputsDest, overwrite = true)
      sApkFile.copyTo(bOutputsDest2, overwrite = true)
      
      val sizeInBytes = finalDest.length()
      val sizeInMb = sizeInBytes.toDouble() / (1024 * 1024)
      println("SUCCESS: Fresh Release APK copied to APK_DOWNLOAD/$finalApkName and .build-outputs/maqi-release.apk")
      println("VERIFICATION: $finalApkName size is $sizeInBytes bytes (${String.format("%.2f", sizeInMb)} MB)")
    } else {
      println("Notice: No release APK found at ${sApkFile.absolutePath}")
    }
  }
}

afterEvaluate {
  tasks.named("assembleDebug") {
    finalizedBy("copyApkOutputs")
  }
  tasks.findByName("assembleRelease")?.let {
    it.finalizedBy("copyReleaseApkOutputs")
  }
}


