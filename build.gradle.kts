import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.changelog")
    id("org.jetbrains.intellij.platform")
}

kotlin {
    jvmToolchain(21)
}

// Read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
dependencies {
    implementation(libs.flexmark)
    implementation(libs.flexmark.autolink)
    implementation(libs.flexmark.strikethrough)
    implementation(libs.flexmark.tables)
    implementation(libs.flexmark.tasklist)
    implementation(libs.jsoup)
    implementation(libs.openhtmltopdf.pdfbox)
    implementation(libs.openhtmltopdf.java2d)
    implementation(libs.poi.ooxml)

    testImplementation(libs.junit)

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        intellijIdea("2025.3.6.1")
        testFramework(TestFrameworkType.Platform)
        bundledPlugin("org.intellij.plugins.markdown")

        // Add plugin dependencies for compilation here, for example:
        // bundledPlugin("com.intellij.java")
    }
}

intellijPlatform {
    pluginVerification {
        ides {
            current()
        }
    }
}
