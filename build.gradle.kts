import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

abstract class DownloadImguiFatTask : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:OutputFile abstract val outputFile: RegularFileProperty

    @TaskAction
    fun download() {
        val f = outputFile.get().asFile
        if (f.exists()) return
        f.parentFile.mkdirs()
        val url = URI("https://github.com/SpaiR/imgui-java/releases/download/v${version.get()}/native-libraries.zip").toURL()
        val zis = ZipInputStream(url.openStream())
        var entry: ZipEntry? = zis.nextEntry
        while (entry != null) {
            if (entry.name == "libimgui-java64.dylib") { f.writeBytes(zis.readBytes()); break }
            zis.closeEntry(); entry = zis.nextEntry
        }
        zis.close()
    }
}

plugins {
    id("java-library")
    id("eclipse")

    id("com.gtnewhorizons.gtnhconvention")
    id("com.gtnewhorizons.retrofuturagradle")
    id("com.github.spotbugs") version "6.1.11"
    id("com.diffplug.spotless") version "6.25.0"
}

group = "github.thehighcruw.dimensium"
// Keep tagged releases and source archives buildable without a Git history.
val baseVersion = providers.gradleProperty("modVersion").get()
version = if ("modVersion" in gradle.startParameter.projectProperties || !file(".git").exists()) {
    baseVersion
} else {
    val anchor = providers.gradleProperty("versionBaseCommit").get()
    val revisions = providers.exec {
        commandLine("git", "rev-list", "--first-parent", "--count", "${anchor}..HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().toIntOrNull()
    if (revisions == null) {
        check(System.getenv("GITHUB_ACTIONS") != "true") { "Version base commit is missing. Fetch full history." }
        logger.warn("Version base commit unavailable, using $baseVersion")
    }
    val (major, minor, patch) = baseVersion.split(".")
    val increment = ((revisions ?: 0) - 1).coerceAtLeast(0)
    "$major.${minor.toInt() + increment}.$patch"
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
        vendor.set(JvmVendorSpec.AZUL)
    }
}

minecraft {
    mcVersion.set("1.7.10")
    username.set("Developer")
    injectedTags.put("VERSION", project.version)
    extraRunJvmArguments.add("-Dorg.lwjgl.openal.libname=/dev/null")
    extraRunJvmArguments.add("-XX:ErrorFile=${rootDir}/run/jvm-crash-%p.log")
    extraRunJvmArguments.add("-XX:+CreateMinidumpOnCrash")
}

tasks.injectTags.configure {
    outputClassName.set("github.thehighcruw.dimensium.Tags")
}

// GuideNH reads packaged Markdown, while the website uses Jekyll front matter and extensionless links.
val guideDocs = tasks.register("generateGuideDocs") {
    val docs = layout.projectDirectory.dir("docs")
    val pages = docs.asFileTree.matching { include("**/*.md") }
    val output = layout.buildDirectory.dir("generated/guideDocs")
    inputs.files(pages).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(output)
    doLast {
        val sources = pages.associateBy { it.relativeTo(docs.asFile).invariantSeparatorsPath.removeSuffix(".md") }
        fun page(id: String) = "manual-" + id.replace('/', '-') + ".md"
        val link = Regex("""\]\(/([^#)]*)(#[^)]*)?\)""")
        for (locale in listOf("_en_us", "_ru_ru")) {
            val dest = output.get().dir("assets/dimensium/guidenh/$locale").asFile
            dest.mkdirs()
            val names = sources.keys.map(::page).toSet()
            dest.listFiles()?.filter { it.name !in names && it.name.startsWith("manual-") && it.extension == "md" }
                ?.forEach { it.delete() }
            for ((id, file) in sources) {
                val raw = file.readText().replace("\r\n", "\n")
                val title = raw.lineSequence().firstOrNull { it.startsWith("title:") }
                    ?.substringAfter(':')?.trim()?.trim('"') ?: file.nameWithoutExtension
                val root = id == "index"
                val heading = if (!root) title else if (locale == "_ru_ru") "Документация (EN)" else "Documentation"
                var dir = id.substringBeforeLast('/', "")
                if (id.endsWith("/index")) dir = dir.substringBeforeLast('/', "")
                while (dir.isNotEmpty() && "$dir/index" !in sources) dir = dir.substringBeforeLast('/', "")
                val parent = if (root) "index.md" else page(if (dir.isEmpty()) "index" else "$dir/index")
                val body = link.replace(raw.substringAfter("\n---\n")) { match ->
                    val target = match.groupValues[1].trimEnd('/').removeSuffix(".md")
                    val key = when {
                        target.isEmpty() -> "index"
                        target in sources -> target
                        "$target/index" in sources -> "$target/index"
                        else -> return@replace match.value
                    }
                    "](./" + page(key) + match.groupValues[2] + ")"
                }
                val safe = heading.replace("'", "''")
                dest.resolve(page(id)).writeText(
                    "---\nnavigation:\n  title: '$safe'\n  parent: $parent\n  position: 100\n---\n\n# $heading\n\n$body"
                )
            }
        }
    }
}

tasks.processResources.configure {
    from(guideDocs)
    val projVersion = project.version.toString()
    inputs.property("version", projVersion)
    filesMatching("mcmod.info") {
        expand(mapOf(
            "modId"            to "dimensium",
            "modName"          to "Dimensium",
            "modVersion"       to projVersion,
            "minecraftVersion" to "1.7.10"
        ))
    }
}

repositories {
    // RFG's Forge repository supports these POM-less JARs. Avoid probing unrelated mirrors for metadata.
    exclusiveContent {
        forRepositories(getByName("forge"))
        filter {
            includeModule("org.scala-lang", "scala-parser-combinators_2.11")
            includeModule("org.scala-lang", "scala-swing_2.11")
            includeModule("org.scala-lang", "scala-xml_2.11")
        }
    }

    maven {
        name = "GTNH Maven"
        url = uri("https://nexus.gtnewhorizons.com/repository/public/")
    }
    mavenCentral()
}


// imgui-java: embed binding + all-platform natives into our mod jar.
// isTransitive=false excludes imgui-java-app's bundled LWJGL3 (lwjgl3ify provides it at runtime).
val imguiEmbed: Configuration by configurations.creating { isTransitive = false }
configurations.implementation.get().extendsFrom(imguiEmbed)
val svgEmbed: Configuration by configurations.creating { isTransitive = false }
configurations.implementation.get().extendsFrom(svgEmbed)

val cpdConfiguration = configurations.create("cpd") {
    @Suppress("DEPRECATION")
    isVisible = false
    isTransitive = true
    description = "PMD and CPD dependencies"
}

dependencies {
    cpdConfiguration("net.sourceforge.pmd:pmd-dist:6.55.0")
}

tasks.register<JavaExec>("cpdCheck") {
    group = "verification"
    description = "Run CPD (copy-paste detection) on main sources"
    classpath = cpdConfiguration
    mainClass.set("net.sourceforge.pmd.cpd.CPD")
    val reportDir = layout.buildDirectory.dir("reports/cpd")
    doFirst {
        reportDir.get().asFile.mkdirs()
    }
    args = listOf(
        "--minimum-tokens", "80",
        "--language", "java",
        "--files", "src/main/java",
        "--format", "text"
    )
    isIgnoreExitValue = true
    doLast {
        println("CPD report: ${reportDir.get().asFile.absolutePath}")
    }
}

val pmdRunTask = tasks.register<JavaExec>("pmdRun") {
    group = "verification"
    description = "Run PMD static analysis on main sources"
    classpath = cpdConfiguration
    mainClass.set("net.sourceforge.pmd.PMD")
    val reportDir = layout.buildDirectory.dir("reports/pmd")
    val reportFile = reportDir.map { it.file("main.xml") }
    doFirst {
        reportDir.get().asFile.mkdirs()
    }
    args = listOf(
        "-d", "src/main/java",
        "-R", "config/pmd-rules.xml",
        "-f", "xml",
        "-r", reportFile.get().asFile.absolutePath,
        "--use-version", "java-17",
        "--no-cache",
        "--failOnViolation", "true"
    )
    isIgnoreExitValue = true
    doLast {
        val report = reportFile.get().asFile
        if (report.exists()) {
            val violations = report.readText().lines().count { "<violation" in it }
            if (violations > 0) {
                println("PMD: $violations violation(s) — see ${report.absolutePath}")
                throw GradleException("PMD found $violations violation(s).")
            } else {
                println("PMD: no violations.")
            }
        }
    }
}

tasks.named("check").configure {
    dependsOn(pmdRunTask)
}

spotless {
    java {
        licenseHeaderFile(file("config/license-header.txt"))
        target("src/main/java/**/*.java", "src/test/java/**/*.java")
        palantirJavaFormat()
    }
}

tasks.test.configure {
    useJUnit()
}

spotbugs {
    toolVersion.set("4.8.6")
    effort.set(com.github.spotbugs.snom.Effort.MAX)
    reportLevel.set(com.github.spotbugs.snom.Confidence.MEDIUM)
    excludeFilter.set(file("config/spotbugs-exclude.xml"))
}

tasks.withType<com.github.spotbugs.snom.SpotBugsTask>().configureEach {
    reports.create("html") { enabled = true }
    reports.create("xml") { enabled = false }
}

val imguiVersion = "1.92.7.1"

// The macOS native in the Maven Central jar is x86_64 only.
// The GitHub release ships a universal fat binary (x86_64 + arm64).
// Download and cache it, then substitute it in the mod jar.
val imguiMacosUniversalDir = layout.buildDirectory.dir("imgui-universal")
val downloadImguiMacosFat by tasks.registering(DownloadImguiFatTask::class) {
    description = "Downloads Imgui Fat JAR for all platforms"

    version.set(imguiVersion)
    outputFile.set(imguiMacosUniversalDir.map { it.file("libimgui-java64.dylib") })
}

// Embed imgui-java classes and natives into the mod jar.
// Exclude the x86_64-only macOS dylib from the Maven artifact; inject the universal one instead.
tasks.named<Jar>("jar") {
    exclude("io/github/crazerium/blockreel/**", "assets/blockreel/**")
    dependsOn(downloadImguiMacosFat)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(imguiEmbed.map { f ->
        if (f.isDirectory) f
        else zipTree(f).matching { exclude("io/imgui/java/native-bin/libimgui-java64.dylib") }
    })
    from(downloadImguiMacosFat.get().outputs.files) {
        into("io/imgui/java/native-bin")
    }
    from(svgEmbed.map { zipTree(it) }) {
        exclude("module-info.class", "META-INF/versions/**", "META-INF/MANIFEST.MF")
    }
}

// Independently installable server-side animation mod, with its own RFG remap.
tasks.register<Jar>("blockReelJar") {
    archiveBaseName.set("blockreel")
    archiveClassifier.set("dev")
    from(sourceSets.main.get().output) { include("io/github/crazerium/blockreel/**", "assets/blockreel/**") }
}
val reobfBlockReelJar = tasks.named("reobfBlockReelJar")
tasks.named("assemble") { dependsOn(reobfBlockReelJar) }

dependencies {
    testImplementation("junit:junit:4.13.2")
    svgEmbed("com.github.weisj:jsvg:1.6.1")
    // Path gizmos allocate projection buffers during construction. Tests never open a display.
    testRuntimeOnly("org.lwjgl.lwjgl:lwjgl:2.9.4-nightly-20150209") { isTransitive = false }

    // imgui-java 1.92.7.1: binding classes + GL3 backend + per-platform natives.
    // Maven Central natives are x86_64 only for macOS; the macOS dylib is replaced above
    // with the universal fat binary (x86_64 + arm64) from the GitHub release.
    imguiEmbed("io.github.spair:imgui-java-binding:$imguiVersion")
    imguiEmbed("io.github.spair:imgui-java-natives-macos:$imguiVersion")
    imguiEmbed("io.github.spair:imgui-java-natives-windows:$imguiVersion")
    imguiEmbed("io.github.spair:imgui-java-natives-linux:$imguiVersion")

    // GTNHLib: compile against the dev jar (deobf), present at runtime in both dev and modpack.
    val gtnhLibDev = "com.github.GTNewHorizons:GTNHLib:0.11.35:dev"
    compileOnly(gtnhLibDev) { isTransitive = false }
    testCompileOnly(gtnhLibDev) { isTransitive = false }
    runtimeOnly(rfg.deobf("com.github.GTNewHorizons:GTNHLib:0.11.35"))
    compileOnly("com.github.GTNewHorizons:NotEnoughItems:2.8.118-GTNH:dev") { isTransitive = false }
    runtimeOnly(rfg.deobf("com.github.GTNewHorizons:NotEnoughItems:2.8.118-GTNH"))
    compileOnly("com.github.GTNewHorizons:GT5-Unofficial:5.09.54.118:dev") { isTransitive = false }

    // Mods to be able to test block detections
    runtimeOnlyNonPublishable("com.github.GTNewHorizons:GT5-Unofficial:5.09.54.118")
    runtimeOnlyNonPublishable("com.github.GTNewHorizons:NEI-Integration:1.5.3")
}
