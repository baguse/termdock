pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "android-ssh-workspace"

include(":app")
include(":core:common")
include(":core:database")
include(":core:security")
include(":core:design-system")
include(":domain:connection")
include(":domain:workspace")
include(":feature:workspace")
include(":feature:sftp")
include(":feature:home")
include(":feature:settings")
include(":transport:api")
include(":transport:direct-tcp")
include(":transport:socks5")
include(":transport:http-connect")
include(":transport:ssh-jump")
include(":integrations:cloudflared")
include(":integrations:local-shell")
include(":ssh:api")
include(":ssh:implementation")
include(":terminal-engine:api")
include(":terminal-engine:renderer")
