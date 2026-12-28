plugins {
    id("java")
    id("com.gtnewhorizons.retrofuturagradle") version "1.4.9"
}

group = "icupdater"
version = "1.0.0"

base {
    archivesName.set("icupdater")
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
    }
}

minecraft {
    mcVersion.set("1.12.2")
    mcpMappingChannel.set("stable")
    mcpMappingVersion.set("39")
    username.set("Developer")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

// A coremod with no @Mod: Forge runs UpdaterPlugin's constructor while it lists the mods folder, before any mod
// is loaded, and the server never hears of it (no mod id in the handshake).
tasks.withType<Jar>().configureEach {
    manifest {
        attributes(
            "FMLCorePlugin" to "icupdater.UpdaterPlugin",
            "Main-Class" to "icupdater.Apply"
        )
    }
}
