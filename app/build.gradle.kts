plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "pp"
    compileSdk = 34
    defaultConfig { applicationId = "my.privatephone"; minSdk = 30; targetSdk = 34; versionCode = 1; versionName = "1.0" }
    flavorDimensions += "role"
    productFlavors {
        create("host") { dimension = "role"; applicationIdSuffix = ".host" }
        create("controller") { dimension = "role"; applicationIdSuffix = ".controller" }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-service:2.8.5")
    for (m in listOf("camera-camera2", "camera-lifecycle")) "hostImplementation"("androidx.camera:$m:1.3.4")
}
