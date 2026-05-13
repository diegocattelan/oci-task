plugins {
    id("java")
    id("org.jetbrains.intellij.platform") version "2.14.0"
}

group = "software.sunnydays.oci.task"
version = "0.1.3"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")

    intellijPlatform {
        intellijIdea("2025.3.2")
        bundledPlugin("com.intellij.tasks")
        pluginVerifier()
        zipSigner()
    }
}

intellijPlatform {
    sandboxContainer = layout.projectDirectory.dir(".sandbox")
    pluginConfiguration {
        id = "software.sunnyday.oci.task"
        name = "OCI Task Connector"
        version = project.version.toString()

        description = """
            Connector for a custom task and issue tracking system.
        """.trimIndent()

        ideaVersion {
            sinceBuild = "253"
        }
    }
}

tasks {
    withType<JavaCompile> {
        options.encoding = "UTF-8"
        sourceCompatibility = "17"
        targetCompatibility = "17"
    }

    named<org.jetbrains.intellij.platform.gradle.tasks.RunIdeTask>("runIde") {
        jvmArgs("-Doci.task.config=${layout.projectDirectory.file(".oci-task.properties").asFile.absolutePath}")
    }
}
