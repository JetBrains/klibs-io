pluginManagement {
    repositories {
        maven {
            url = uri("https://cache-redirector.jetbrains.com/repo1.maven.org/maven2")
        }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        maven {
            url = uri("https://cache-redirector.jetbrains.com/repo1.maven.org/maven2")
        }
        gradlePluginPortal()
    }
}

rootProject.name = "klibs-io-notifier"
