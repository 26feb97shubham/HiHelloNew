import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.kapt)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
    alias(libs.plugins.navigation.safeargs.kotlin)
}

// Load keystore properties
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(keystorePropertiesFile.inputStream())
}

android {
    namespace = "com.app.hihlo"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.app.hihlo"
        minSdk = 29
        targetSdk = 36
        versionCode = 27
        versionName = "1.0.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        multiDexEnabled = true
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        debug {
/*            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"*/
            signingConfig = signingConfigs.getByName("release")
            buildConfigField("String", "BASE_URL_API", "\"https://hihlo.com/api/v1/\"")
        }

        release {
            buildConfigField("String", "BASE_URL_API", "\"https://hihlo.com/api/v1/\"")
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        dataBinding = true
        buildConfig = true
    }

    lint {
        disable += setOf(
            "IconLauncherShape",
            "LogNotTimber",
            "MergeRootFrame",
            "TypographyEllipsis"
        )

        baseline = file("lint-baseline.xml")
    }

    flavorDimensions += "uploader"

    productFlavors {
        // ── Original AWS S3 backend (unchanged, safe rollback) ──────────────
        create("s3") {
            dimension = "uploader"
            // No suffix — keeps the existing com.app.hihlo / com.app.hihlo.beta IDs
            buildConfigField("Boolean", "USE_BUNNY", "false")
            buildConfigField("String",  "BUNNY_LIBRARY_ID",       "\"\"")
            buildConfigField("String",  "BUNNY_STREAM_API_KEY",   "\"\"")
            buildConfigField("String",  "BUNNY_STREAM_CDN",       "\"\"")
            buildConfigField("String",  "BUNNY_STORAGE_ZONE",     "\"\"")
            buildConfigField("String",  "BUNNY_STORAGE_API_KEY",  "\"\"")
            buildConfigField("String",  "BUNNY_STORAGE_CDN",      "\"\"")
        }

        // ── Bunny.net backend (video → Stream, image → Storage) ─────────────
        create("bunny") {
            dimension = "uploader"
            applicationIdSuffix = ".bunny"   // com.app.hihlo.bunny(.beta)
            versionNameSuffix = "-bunny"
            buildConfigField("Boolean", "USE_BUNNY", "true")
            // Bunny Stream — Library 742542
            buildConfigField("String", "BUNNY_LIBRARY_ID",     "\"742542\"")
            buildConfigField("String", "BUNNY_STREAM_API_KEY", "\"8a2363d8-afa2-48e9-bd0399f5e855-3780-4aef\"")
            buildConfigField("String", "BUNNY_STREAM_CDN",     "\"vz-001c4556-1c0.b-cdn.net\"")
            // Bunny Storage — Zone: hihlo
            buildConfigField("String", "BUNNY_STORAGE_ZONE",    "\"hihlo\"")
            buildConfigField("String", "BUNNY_STORAGE_API_KEY", "\"e3a88230-890f-47ba-ad1feca0b6b7-7d4c-44c6\"")
            buildConfigField("String", "BUNNY_STORAGE_CDN",     "\"hihlo.b-cdn.net\"")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()

            include(
                "armeabi-v7a",
                "arm64-v8a"
            )

            isUniversalApk = true
            //isUniversalApk = false//Mani made it false
        }
    }
}

dependencies {
    // Screen-size based dimensions: @dimen/_Nsdp (sizes) and @dimen/_Nssp (text)
    implementation(libs.intuit.sdp)
    implementation(libs.intuit.ssp)
    
    
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.media3.exoplayer.hls)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    //Constraint Layout
    implementation(libs.constraint.layout)

    //Glide
    implementation(libs.glide)

    //Coil for SVG Image
    implementation(libs.bundles.coil.all)

    //Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.bundles.firebase.all)

    //Fragment Ktx
    implementation(libs.fragment.ktx)

    //Viewmodel LiveData
    implementation(libs.bundles.lifecycle.all)

    //Permission
    implementation(libs.android.permission)

    //Rx-Java
    implementation(libs.bundles.rx.java.all)

    //Retrofit
    implementation(libs.bundles.retrofit.all)

    //Okhttp
    implementation(libs.bundles.okhttp.all)

    //Gson
    implementation(libs.gson)

    //Swipe Refresh Layout
    implementation(libs.androidx.swiperefreshlayout)
    implementation("io.github.scwang90:refresh-layout-kernel:2.1.1")

    //Navigation
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)

    //Vide Trimmer
    implementation(project(":video-trimmer"))

    //DataSource
    implementation(libs.androidx.media3.datasource)

    //Agora
    implementation(libs.full.sdk)

    //AmazonAws
    implementation(libs.amazon.aws)
    implementation(libs.amazon.aws.core)

    //ExoPlayer
    implementation(libs.bundles.exoplayer.all)
    // Effects (crop, filter, text overlay) for background video export.
    implementation(libs.media3.effect)

    //Play Service Auth
    implementation(libs.play.services.auth)

    //Crop
    implementation(project(":ucrop"))

    //SeekBar
    implementation(libs.waveform.seekbar)

    //Razorpay
    implementation(libs.razorpay.checkout)

    //Scroll Picker
    implementation(libs.scrollpicker)

    //Photo Editor
    implementation(libs.photoeditor)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    //Indicator
    implementation("ru.tinkoff.scrollingpagerindicator:scrollingpagerindicator:1.2.5")

    // Frosted-glass (blurred) floating bottom nav, Instagram style (Ajay 2026-12-13). JitPack.
    implementation("com.github.Dimezis:BlurView:version-4.0.0")

    //Otp View
    implementation(libs.otp)

    // Bunny Stream SDK — only compiled into the 'bunny' flavor
    "bunnyImplementation"(libs.bunny.stream.api)
    val cameraxVersion = "1.4.0"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
}

configurations.all {
    resolutionStrategy {
        force("com.razorpay:checkout:1.6.40")
    }
}
