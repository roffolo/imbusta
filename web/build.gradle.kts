import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
    kotlin("multiplatform") version "2.4.20"
    kotlin("plugin.compose") version "2.4.20"
    kotlin("plugin.serialization") version "2.4.20"
    id("org.jetbrains.compose") version "1.13.0"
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

// I caratteri per le scritture che Archivo non ha: i nomi dei file li decide Compose, quindi si leggono dai suoi sorgenti.
// Si scaricano una volta in build/caratteri e si mettono accanto all'app, così il telefono non chiede niente a Google.
val composeSources: Configuration by configurations.creating { isTransitive = false }
dependencies { composeSources("org.jetbrains.compose.ui:ui-wasm-js:1.13.0:sources@jar") }

val caratteri by tasks.registering {
    val sources = composeSources
    val dir = layout.buildDirectory.dir("caratteri")
    inputs.files(sources)
    outputs.dir(dir)
    doLast {
        val list = ZipFile(sources.singleFile).use { zip ->
            val entry = zip.entries().asSequence().first { it.name.endsWith("/NotoFontFallbackData.web.kt") }
            Regex("url = \"([^\"]+)\"").findAll(zip.getInputStream(entry).reader().readText()).map { it.groupValues[1] }.toSet()
        }
        check(list.size > 100) { "Elenco dei caratteri non trovato in Compose" }
        val root = dir.get().asFile
        list.toList().parallelStream().forEach { name ->
            val file = root.resolve(name)
            if (!file.exists()) {
                file.parentFile.mkdirs()
                file.writeBytes(URI("https://fonts.gstatic.com/s/$name").toURL().openStream().use { it.readBytes() })
            }
        }
    }
}

// Il service worker conosce i file da tenere e cambia versione solo quando ne cambia uno.
tasks.matching { it.name == "wasmJsBrowserDistribution" }.configureEach {
    dependsOn(caratteri)
    doLast {
        val dir = layout.buildDirectory.dir("dist/wasmJs/productionExecutable").get().asFile
        val files = dir.walk().filter { it.isFile && "caratteri" !in it.relativeTo(dir).path && it.name != "sw.js" && it.extension !in setOf("map", "txt") }.sortedBy { it.path }.toList()
        val hash = MessageDigest.getInstance("SHA-256")
        files.forEach { hash.update(it.readBytes()) }
        copy {
            from(caratteri)
            from("../licenses/Noto-OFL.txt")
            into(dir.resolve("caratteri"))
        }
        val list = listOf("./") + files.map { it.relativeTo(dir).invariantSeparatorsPath }.filter { it != "index.html" }
        val worker = projectDir.resolve("src/wasmJsMain/resources/sw.js").readText()
        dir.resolve("sw.js").writeText(
            worker.replace("@VERSION@", hash.digest().take(6).joinToString("") { "%02x".format(it) })
                .replace("@FILES@", list.joinToString("', '", "['", "']")),
        )
    }
}
