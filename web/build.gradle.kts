import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import java.security.MessageDigest

plugins {
    kotlin("multiplatform") version "2.2.21"
    kotlin("plugin.compose") version "2.2.21"
    kotlin("plugin.serialization") version "2.2.21"
    id("org.jetbrains.compose") version "1.10.3"
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName = "imbusta"
        browser { commonWebpackConfig { outputFileName = "imbusta.js" } }
        binaries.executable()
    }
    sourceSets {
        val wasmJsMain by getting {
            // Le stesse regole e le stesse schermate dell'app Android, senza i pezzi che parlano con il telefono.
            kotlin.srcDir("../app/src/main/java")
            kotlin.exclude("**/platform/Platform.kt", "**/platform/Archive.kt", "**/MainActivity.kt", "**/ImbustaApplication.kt", "**/LowStockNotifier.kt", "**/data/Store.kt")
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
            }
        }
    }
}

// Il carattere sta una volta sola, nell'app Android.
tasks.named<Copy>("wasmJsProcessResources") { from("../app/src/main/res/font") }

// Il service worker conosce i file da tenere e cambia versione solo quando ne cambia uno.
tasks.matching { it.name == "wasmJsBrowserDistribution" }.configureEach {
    doLast {
        val dir = layout.buildDirectory.dir("dist/wasmJs/productionExecutable").get().asFile
        val files = dir.walk().filter { it.isFile && it.name != "sw.js" && it.extension !in setOf("map", "txt") }.sortedBy { it.path }.toList()
        val hash = MessageDigest.getInstance("SHA-256")
        files.forEach { hash.update(it.readBytes()) }
        val list = listOf("./") + files.map { it.relativeTo(dir).invariantSeparatorsPath }.filter { it != "index.html" }
        val worker = projectDir.resolve("src/wasmJsMain/resources/sw.js").readText()
        dir.resolve("sw.js").writeText(
            worker.replace("@VERSION@", hash.digest().take(6).joinToString("") { "%02x".format(it) })
                .replace("@FILES@", list.joinToString("', '", "['", "']")),
        )
    }
}
