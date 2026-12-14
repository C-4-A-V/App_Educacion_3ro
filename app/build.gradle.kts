import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val servidorUrl = providers.gradleProperty("mpazServidorUrl")
    .orElse("https://mpaz-pro.onrender.com/").get()
val claveSupabase = providers.gradleProperty("mpazSupabasePublishableKey").orElse("").get()
require(claveSupabase.isEmpty() || claveSupabase.matches(Regex("sb_publishable_[A-Za-z0-9_-]+"))) {
    "Usa solo la clave publicable de Supabase."
}

fun validarServidor(url: String, permitirLocal: Boolean = false): String {
    val uri = URI(url)
    require((uri.scheme == "https" || (permitirLocal && uri.scheme == "http" && uri.host == "127.0.0.1")) &&
        !uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null &&
        !uri.host.endsWith(".invalid", ignoreCase = true) && url.endsWith("/") &&
        url.none { it == '"' || it == '\\' }) {
        "Configura una URL HTTPS terminada en /, sin credenciales ni parámetros; HTTP solo en 127.0.0.1 para pruebas."
    }
    return url
}

android {
    namespace = "com.example.mpazpro"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.mpazpro"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.4.1-reconstruccion"
        buildConfigField("String", "MPAZ_SUPABASE_URL", "\"https://trtfxqsdisjnotkegvvz.supabase.co/\"")
        buildConfigField("String", "MPAZ_SUPABASE_PUBLISHABLE_KEY", "\"$claveSupabase\"")

        val aulaEnLinea = providers.gradleProperty("mpazAulaEnLinea").orElse("true").get() == "true"
        buildConfigField("boolean", "AULA_EN_LINEA", aulaEnLinea.toString())
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val ruta = providers.environmentVariable("MPAZ_FIRMA_ARCHIVO").orNull
        val claveAlmacen = providers.environmentVariable("MPAZ_FIRMA_ALMACEN").orNull
        val alias = providers.environmentVariable("MPAZ_FIRMA_ALIAS").orNull
        val claveLlave = providers.environmentVariable("MPAZ_FIRMA_CLAVE").orNull
        val valoresFirma = listOf(ruta, claveAlmacen, alias, claveLlave)
        require(valoresFirma.all { it.isNullOrBlank() } || valoresFirma.all { !it.isNullOrBlank() }) {
            "Configura las cuatro variables MPAZ_FIRMA_* o ninguna; no se permite una firma parcial."
        }
        if (valoresFirma.all { !it.isNullOrBlank() }) {
            create("firmaExterna") {
                storeFile = file(requireNotNull(ruta))
                storePassword = claveAlmacen
                keyAlias = alias
                keyPassword = claveLlave
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".reconstruccion"
            val url = validarServidor(providers.gradleProperty("mpazServidorPruebasUrl").orElse(servidorUrl).get(), permitirLocal = true)
            buildConfigField("String", "URL_SERVIDOR", "\"$url\"")
        }
        release {
            val urlServidor = validarServidor(servidorUrl)
            buildConfigField("String", "URL_SERVIDOR", "\"$urlServidor\"")
            // Sin la clave del equipo, release se genera sin firmar. Nunca sustituirla
            // silenciosamente por la clave de depuración de otro computador.
            signingConfig = signingConfigs.findByName("firmaExterna")
            // R8 partial optimization causes IllegalAccessError during startup on Android 16.
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.material3.window.size)
    implementation(libs.androidx.material3.navigation.suite)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.coil.compose)
    implementation(libs.androidx.datastore.preferences)
}

// GUARDAR UNA DESCRIPCION PARA FUTURAS MIGRACIONES
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
