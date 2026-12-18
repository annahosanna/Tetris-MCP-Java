plugins {
    java
    application
    id("com.gradleup.shadow") version "9.6.1"
}

group = "com.example.mcp"
version = "1.0.0"

java {
    // toolchain {
    //     languageVersion.set(JavaLanguageVersion.of(21))
    // }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("io.vertx:vertx-web:5.2.4")
    implementation("io.modelcontextprotocol.sdk:mcp:2.2.1")
}

application {
    mainClass.set("com.example.mcp.tetris.TetrisMcpVerticle")
}

tasks.shadowJar {
    archiveBaseName.set("tetris-mcp-server")
    archiveClassifier.set("all")
    archiveVersion.set(project.version.toString())

    // Required so Vert.x and MCP SDK META-INF/services SPI providers are merged rather than overwritten
    mergeServiceFiles()

    // Strip third-party JAR signature files to avoid SecurityException at runtime
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")

    manifest {
        attributes["Main-Class"] = application.mainClass.get()
    }
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
