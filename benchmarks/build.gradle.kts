plugins {
    id("java")
    id("application")
}

dependencies {
    implementation(project(":limiter-core"))
    implementation("org.openjdk.jmh:jmh-core:1.37")
    annotationProcessor("org.openjdk.jmh:jmh-generator-annprocess:1.37")
}

application {
    mainClass.set("org.openjdk.jmh.Main")
}
