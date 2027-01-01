import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.cajapos.mqplvx"
    minSdk = 24
    targetSdk = 36
    // Esquema: versionName MAJOR.MINOR.PATCH y versionCode = MAJOR*10000 + MINOR*100 + PATCH.
    // 2.0.0 = cambio de marca a NOMA Suite (mismo paquete, mismos datos).
    versionCode = 20000
    versionName = "2.0.0"

    // Solo ARM: los telefonos y tablets reales. x86 era para emuladores y pesaba 23 MB.
    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Solo ARM: los telefonos y tablets reales. x86 era para emuladores y pesaba 23 MB.
    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }

    val masterEnvProps = Properties()
    listOf(rootProject.file(".env.example"), rootProject.file(".env")).forEach { envFile ->
      if (envFile.exists()) {
        envFile.inputStream().use { masterEnvProps.load(it) }
      }
    }
    fun masterEnvString(name: String): String {
      val raw = (System.getenv(name) ?: masterEnvProps.getProperty(name) ?: "").trim().removeSurrounding("\"")
      val escaped = raw.replace("\\", "\\\\").replace("\"", "\\\"")
      return "\"$escaped\""
    }
    buildConfigField("String", "MASTER_USER", masterEnvString("MASTER_USER"))
    buildConfigField("String", "MASTER_PIN", masterEnvString("MASTER_PIN"))
    buildConfigField("String", "MASTER_LICENSE_KEY", masterEnvString("MASTER_LICENSE_KEY"))
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  // Dos perfiles con el mismo codigo: "normal" es el de siempre y "lite" es el del equipo lento
  // (sin animaciones, resolucion fija y comandos por voz locales con Vosk).
  flavorDimensions += "perfil"
  productFlavors {
    create("normal") {
      dimension = "perfil"
      buildConfigField("boolean", "PERFIL_LITE", "false")
    }
    create("lite") {
      dimension = "perfil"
      buildConfigField("boolean", "PERFIL_LITE", "true")
      versionNameSuffix = "-lite"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      // R8: el dex era un tercio del APK. Sin ofuscar, para que los errores se lean y para no
      // romper nada por reflexion (el kiosco depende del administrador de dispositivos).
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Para los APK de kiosco: firmar con la clave de depuracion asi instala encima de lo que
      // ya tiene Leonardo (el keystore de subida no esta en el repositorio).
      signingConfig = if (project.hasProperty("trialSigning")) {
        signingConfigs.getByName("debugConfig")
      } else {
        signingConfigs.getByName("release")
      }
      // En produccion la app NO se marca como testOnly: Play no acepta apps asi.
      manifestPlaceholders["testOnlyApp"] = "false"
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
      // En las compilaciones de prueba si: permite quitar el dueno del dispositivo con
      // adb shell dpm remove-active-admin sin restablecer el telefono.
      manifestPlaceholders["testOnlyApp"] = "true"
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Robolectric descarga su jar android-all en tiempo de ejecucion. En CI ese fetch falla
// (sin salida directa a Maven desde el proceso de pruebas), asi que se resuelve como
// dependencia de Gradle y Robolectric corre en modo offline contra esa copia local.
// Un solo SDK para todas las pruebas: dos versiones obligan a bajar dos jars de ~100 MB
// y Maven Central limita por IP cuando se repiten las corridas.
val robolectricSdk34 by configurations.creating {
  isCanBeConsumed = false
  isCanBeResolved = true
}

val robolectricDepsDir = layout.buildDirectory.dir("robolectric-deps")

val copyRobolectricDeps by tasks.registering(Copy::class) {
  from(robolectricSdk34)
  into(robolectricDepsDir)
}

tasks.withType(org.gradle.api.tasks.testing.Test::class.java).configureEach {
  dependsOn(copyRobolectricDeps)
  systemProperty("robolectric.offline", "true")
  systemProperty("robolectric.dependency.dir", robolectricDepsDir.get().asFile.absolutePath)
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("MASTER_USER")
  ignoreList.add("MASTER_PIN")
  ignoreList.add("MASTER_LICENSE_KEY")
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // Lector de codigos de barra en la pantalla de productos.
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)

  implementation(platform(libs.supabase.bom))
  implementation(libs.supabase.postgrest)
  implementation(libs.supabase.auth)
  implementation(libs.supabase.realtime)
  implementation(libs.supabase.storage)
  implementation(libs.ktor.client.core)
  implementation(libs.ktor.client.okhttp)
  implementation(libs.ktor.client.websockets)
  
  implementation(libs.kotlinx.serialization.json)

  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.logback.android)
  // Vosk solo en el perfil lite: el perfil normal no lleva el motor de voz ni el modelo.
  "liteImplementation"("com.alphacephei:vosk-android:0.3.75")

  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.firestore)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.firebase.auth)
  implementation(libs.kotlinx.coroutines.play.services)
  
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation("com.patrykandpatrick.vico:compose:1.13.1")
  implementation("com.patrykandpatrick.vico:compose-m3:1.13.1")
  implementation("com.patrykandpatrick.vico:core:1.13.1")
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  robolectricSdk34("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
