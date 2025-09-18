pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/jcenter")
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
        // ✅ 只使用阿里云镜像（替代 mavenCentral 和 google）
        maven("https://maven.aliyun.com/repository/public") {
            name = "AliyunCentral"
            // 包含所有来自 Maven Central 的包
        }
        maven("https://maven.aliyun.com/repository/google") {
            name = "AliyunGoogle"
        }

        mavenCentral()
        google()
    }
}

rootProject.name = "Chips"
include(":app")
 