pluginManagement {
    repositories {
        google()
        maven { url = uri("https://repo1.maven.org/maven2") }
        // nijatva-guard: the build fails if Google Play Services, Firebase, Play Core or an
        // ad/analytics SDK is on any classpath. Published to GitHub Packages, which needs a
        // token even to read - GITHUB_TOKEN in CI, a PAT with read:packages locally.
        maven {
            name = "NijatvaGuard"
            url = uri("https://maven.pkg.github.com/nijatva/nijatva-guard")
            credentials {
                username = System.getenv("GITHUB_ACTOR") ?: ""
                password = System.getenv("GITHUB_TOKEN") ?: ""
            }
        }
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven { url = uri("https://repo1.maven.org/maven2") }
        // nijatva-core: the shared signature kit. Not used yet - the nine Java files under
        // com/nijatva/signature are still copied inline, because core 1.0.0 predates the
        // regenerated figures. Consume this instead once core publishes 1.0.1:
        //     implementation("com.nijatva:signature:1.0.1")
        maven {
            name = "NijatvaCore"
            url = uri("https://maven.pkg.github.com/nijatva/nijatva-core")
            credentials {
                username = System.getenv("GITHUB_ACTOR") ?: ""
                password = System.getenv("GITHUB_TOKEN") ?: ""
            }
        }
    }
}

rootProject.name = "NijatvaGallery"
include(":app")
