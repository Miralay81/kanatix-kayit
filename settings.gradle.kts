pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // spake2-android (eşleştirme kodu şifrelemesi) sadece JitPack'te var; sadece o grup oradan alınır
        exclusiveContent {
            forRepository { maven { url = uri("https://jitpack.io") } }
            filter { includeGroup("com.github.MuntashirAkon.spake2-java") }
        }
    }
}
rootProject.name = "KanatixKayit"
include(":app")
include(":libadb")
