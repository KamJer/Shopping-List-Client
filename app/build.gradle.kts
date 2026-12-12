plugins {
    alias(libs.plugins.androidApplication)
}

android {
    namespace = "pl.kamjer.shoppinglist"
    compileSdk = 36

    buildFeatures {
        buildConfig = true
    }

    val serverHost = providers.gradleProperty("SERVER_HOST").orElse("192.168.1.19").get()

    defaultConfig {
        applicationId = "pl.kamjer.shoppinglist"
        minSdk = 26
        targetSdk = 36
        versionCode = 37
        versionName = "3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            buildConfigField("String", "RECIPE_URL", "\"recipe.kamjer.online\"")
            buildConfigField("String", "SHOPPING_URL", "\"shoppinglist.kamjer.online\"")
            buildConfigField("String", "USER_URL", "\"user.kamjer.online\"")
            buildConfigField("String", "WEBSOCKET_BASE_URL", "\"wss://\"")
            buildConfigField("String", "HTTP_BASE_URL", "\"https://\"")
        }
        debug {
            buildConfigField("String", "SHOPPING_URL", "\"${serverHost}:5443\"")
            buildConfigField("String", "RECIPE_URL", "\"${serverHost}:6443\"")
            buildConfigField("String", "USER_URL", "\"${serverHost}:4443\"")
            buildConfigField("String", "WEBSOCKET_BASE_URL", "\"ws://\"")
            buildConfigField("String", "HTTP_BASE_URL", "\"http://\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    dependenciesInfo {
        includeInApk = true
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.room.runtime)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter)
    implementation(libs.retrofit.scalar)
    implementation(libs.androidx.recyclerView)
    implementation(libs.zetetic.security)
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.navigation.ui)
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.guava)
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.room.compiler)
    testImplementation(libs.junit)
    testCompileOnly(libs.lombok)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
    testAnnotationProcessor(libs.lombok)
}