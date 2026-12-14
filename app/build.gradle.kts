plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.weback.robot"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.weback.robot"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-alpha"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        buildConfigField("boolean", "PILOT_INTERNET_CAPABLE", "false")
        buildConfigField("boolean", "LOCAL_LAN_CAPABLE", "false")
        buildConfigField("String", "APP_CONNECTIVITY_MODE", "\"OFFLINE\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ""
        }
        create("pilot") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".pilot"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "PILOT_INTERNET_CAPABLE", "true")
            buildConfigField("String", "APP_CONNECTIVITY_MODE", "\"PILOT\"")
        }
        create("local") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".local"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "PILOT_INTERNET_CAPABLE", "false")
            buildConfigField("boolean", "LOCAL_LAN_CAPABLE", "true")
            buildConfigField("String", "APP_CONNECTIVITY_MODE", "\"LOCAL_READ_ONLY\"")
        }
        create("control") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".control"
            matchingFallbacks += listOf("debug")
            isDebuggable = false
            val pin = providers.gradleProperty("controlProfileSha256").orNull.orEmpty()
            require(pin.isEmpty() || pin.matches(Regex("[a-f0-9]{64}")))
            buildConfigField("String", "CONTROL_PROFILE_SHA256", "\"$pin\"")
            buildConfigField("String", "APP_CONNECTIVITY_MODE", "\"CONTROL\"")
        }
    }

    // Target androidTest instrumentation APK against com.weback.robot.pilot for TEST-PILOT-460 Keystore verification
    testBuildType = "pilot"

    sourceSets {
        getByName("debug").java.srcDir("src/cloudPilot/java")
        getByName("pilot").java.srcDir("src/cloudPilot/java")
        getByName("control").java.srcDirs("src/cloudPilot/java", "src/release/java")
        getByName("testDebug").java.srcDir("src/testCloudPilot/java")
        getByName("testPilot").java.srcDir("src/testCloudPilot/java")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        warningsAsErrors = false
        xmlReport = true
        htmlReport = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    add("pilotImplementation", platform(libs.androidx.compose.bom))
    add("pilotImplementation", libs.androidx.compose.ui.test.manifest)
    add("localImplementation", platform(libs.androidx.compose.bom))
    add("localImplementation", libs.androidx.compose.ui.test.manifest)
}
