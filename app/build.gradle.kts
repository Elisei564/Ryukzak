plugins {
    id("com.android.application")
}

android {
    namespace = providers.gradleProperty("appPackage").get()
    compileSdk = providers.gradleProperty("appCompileSdk").get().toInt()
    buildToolsVersion = providers.gradleProperty("appBuildTools").get()

    defaultConfig {
        applicationId = providers.gradleProperty("appPackage").get()
        minSdk = providers.gradleProperty("appMinSdk").get().toInt()
        targetSdk = providers.gradleProperty("appTargetSdk").get().toInt()
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}
