plugins {
    id("com.anatero.library")
    id("com.anatero.library-publish")
}

kotlin {
    explicitApi()

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.compilations.getByName("main").cinterops.create("AnateroFirebase") {
            definitionFile.set(layout.projectDirectory.file("src/nativeInterop/cinterop/AnateroFirebase.def"))
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":analytics"))
            api("com.anatero.kmp:logger:1.0.0")
        }
        // Not Apache-2.0, MIT or BSD, so it is never brought along: the app adds Firebase itself.
        androidMain.dependencies {
            compileOnly("com.google.firebase:firebase-analytics:24.0.0")
        }
        jvmMain.dependencies {
            implementation(anatero.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(anatero.kotlinx.coroutines.test)
        }
    }
}

// iOS's factory differs from the web's here. Linux can't build iOS and takes its API from the web's, so only macOS,
// which builds every target, can check api/ or update it.
tasks.named { it == "checkKotlinAbi" }.configureEach {
    val isMac = System.getProperty("os.name").startsWith("Mac")
    onlyIf("only macOS builds every target") { isMac }
}
