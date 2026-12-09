rootProject.name = "rate-limiter-gateway"

include("limiter-core")
include("gateway")
include("benchmarks")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}
