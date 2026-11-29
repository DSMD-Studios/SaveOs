// Lógica de detección en JVM puro: se prueba sin teléfono ni emulador.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.zxing.core)
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
