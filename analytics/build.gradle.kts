plugins {
    id("com.anatero.library")
    id("com.anatero.library-publish")
}

kotlin {
    explicitApi()

    sourceSets {
        commonMain.dependencies {
            api("com.anatero.kmp:settings:1.0.0")
            api(anatero.kotlinx.coroutines.core)
            api("com.anatero.kmp:logger:1.0.0")
        }
        commonTest.dependencies {
            implementation(project(":analytics-testing"))
            implementation(anatero.kotlinx.coroutines.test)
        }
    }
}
