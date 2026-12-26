import java.util.Properties

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
val releaseVersion = Properties().apply { rootProject.file("version.properties").inputStream().use(::load) }
android {
    namespace = "io.github.yehudashor.shulayim"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.yehudashor.shulayim"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.environmentVariable("SHULAYIM_VERSION_CODE").orNull?.toInt() ?: releaseVersion.getProperty("versionCode").toInt()
        versionName = providers.environmentVariable("SHULAYIM_VERSION_NAME").orNull ?: releaseVersion.getProperty("versionName")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }
    signingConfigs {
        providers.environmentVariable("SHULAYIM_KEYSTORE").orNull?.let { path ->
            create("distribution") {
                storeFile = file(path)
                storeType = "PKCS12"
                storePassword = providers.environmentVariable("SHULAYIM_STORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("SHULAYIM_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("SHULAYIM_KEY_PASSWORD").orNull
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("distribution")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { unitTests.isIncludeAndroidResources = true; animationsDisabled = true }
    lint { abortOnError = true; checkReleaseBuilds = true }
}
dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
