// Test-only stand-ins for real Quest games, for exercising Hangar in the Spatial Simulator.
// Each flavor uses the real game's package name, so Hangar scans, classifies (VR, sideloaded),
// fetches MetaMetadata art and launches them like the real thing. They open a blank screen.
// Never install these on a headset that has the real games: the package names would clash.
plugins {
    id("com.android.application")
}

android {
    namespace = "dev.bla1ze.hangar.stub"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 32
        targetSdk = 34
        versionCode = 1
        versionName = "stub"
    }
    buildFeatures { resValues = true }
    flavorDimensions += "game"
    productFlavors {
        create("beatsaber") {
            dimension = "game"
            applicationId = "com.beatgames.beatsaber"
            resValue("string", "stub_label", "Beat Saber")
        }
        create("pinballfx") {
            dimension = "game"
            applicationId = "com.zenstudios.PFXVRQuest"
            resValue("string", "stub_label", "Pinball FX VR")
        }
        create("bladeandsorcery") {
            dimension = "game"
            applicationId = "com.Warpfrog.BladeAndSorcery"
            resValue("string", "stub_label", "Blade & Sorcery: Nomad")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
