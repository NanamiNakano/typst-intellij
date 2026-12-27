plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
}

gradlePlugin {
    plugins {
        register("cargoVersion") {
            id = "dev.thynanami.gradle.cargo-version"
            implementationClass = "dev.thynanami.gradle.cargo.CargoVersionPlugin"
        }
        register("vendor") {
            id = "dev.thynanami.gradle.vendor"
            implementationClass = "dev.thynanami.gradle.vendor.VendorPlugin"
        }
    }
}

dependencies {
    implementation("org.tomlj:tomlj:1.1.1")
    testImplementation("junit:junit:4.13.2")
}
