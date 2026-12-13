// libadb-android (MuntashirAkon), JemRec'in yamalı kopyası. Lisans: COPYING / LICENSES
plugins {
    id("com.android.library")
}

android {
    namespace = "io.github.muntashirakon.adb"
    compileSdk = 35
    defaultConfig { minSdk = 31 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.annotation:annotation:1.10.0")
    implementation("org.bouncycastle:bcprov-jdk15to18:1.87")
    implementation("com.github.MuntashirAkon.spake2-java:spake2-android:2.2.1")
}
