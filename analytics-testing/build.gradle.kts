plugins {
    id("com.anatero.library")
    id("com.anatero.library-publish")
}

kotlin {
    explicitApi()

    sourceSets {
        commonMain.dependencies {
            api(project(":analytics"))
        }
    }
}
