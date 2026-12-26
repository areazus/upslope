plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "us.areaz.elliptical"
    compileSdk = 34
    defaultConfig {
        applicationId = "us.areaz.elliptical"
        minSdk = 28
        targetSdk = 28
        versionCode = 41
        versionName = "0.20.1"
    }
    lint { disable += "ExpiredTargetSdkVersion" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { testImplementation("junit:junit:4.13.2") }
// Tests read the trails, so a changed trail has to run them again.
tasks.withType<Test>().configureEach { inputs.dir("src/main/assets/trails") }
