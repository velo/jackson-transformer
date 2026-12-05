plugins {
    `java-gradle-plugin`
    id("com.gradle.plugin-publish") version "2.2.1"
}

val parentPom = file("../pom.xml").readText()
val mavenVersion = Regex("<artifactId>jackson-transformer-parent</artifactId>\\s*<version>([^<]+)</version>")
    .find(parentPom)!!.groupValues[1]
val jackson3Version = Regex("<jackson3.version>([^<]+)</jackson3.version>").find(parentPom)!!.groupValues[1]
val jackson2Version = Regex("<jackson2.version>([^<]+)</jackson2.version>").find(parentPom)!!.groupValues[1]
val asmVersion = Regex("<asm.version>([^<]+)</asm.version>").find(parentPom)!!.groupValues[1]
val coreSourceRoot = file("../jackson-transformer-core/src/main")

if (version == Project.DEFAULT_VERSION) {
    version = mavenVersion
}

repositories {
    mavenCentral()
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(17) }
}

dependencies {
    listOf("asm", "asm-commons", "asm-tree", "asm-analysis").forEach { implementation("org.ow2.asm:$it:$asmVersion") }
}

val coreFilteredResources = tasks.register<Sync>("coreFilteredResources") {
    from(coreSourceRoot.resolve("filtered-resources"))
    into(layout.buildDirectory.dir("generated/core-resources"))
    inputs.property("versions", jackson3Version + jackson2Version)
    filter { it.replace("\${jackson3.version}", jackson3Version).replace("\${jackson2.version}", jackson2Version) }
}

sourceSets.main {
    java.srcDir(coreSourceRoot.resolve("java"))
    resources.srcDir(coreSourceRoot.resolve("resources"))
    resources.srcDir(coreFilteredResources)
}

tasks.javadoc {
    include("com/marvinformatics/jackson/transformer/gradle/**")
    javadocTool = javaToolchains.javadocToolFor { languageVersion = JavaLanguageVersion.of(25) }
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:all,-missing", "-quiet")
}

val functionalTest by sourceSets.creating

configurations[functionalTest.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[functionalTest.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())

dependencies {
    "functionalTestImplementation"(platform("org.junit:junit-bom:6.1.3"))
    "functionalTestImplementation"("org.junit.jupiter:junit-jupiter")
    "functionalTestImplementation"("org.assertj:assertj-core:3.27.7")
    "functionalTestRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

val functionalTestTask = tasks.register<Test>("functionalTest") {
    testClassesDirs = functionalTest.output.classesDirs
    classpath = functionalTest.runtimeClasspath
    useJUnitPlatform()
    systemProperty("jackson2.version", jackson2Version)
    systemProperty("jackson3.version", jackson3Version)
}

tasks.check { dependsOn(functionalTestTask) }

gradlePlugin {
    website = "https://velo.github.io/jackson-transformer/"
    vcsUrl = "https://github.com/velo/jackson-transformer"
    testSourceSets(functionalTest)
    plugins {
        create("jacksonTransformer") {
            id = "com.marvinformatics.jackson-transformer"
            implementationClass = "com.marvinformatics.jackson.transformer.gradle.JacksonTransformerPlugin"
            displayName = "Jackson Transformer"
            description = "Produces a Jackson 3 (or Jackson 2) variant of a jar and runs the project's tests against it."
            tags = listOf("jackson", "jackson3", "bytecode", "migration")
        }
        create("jacksonTransformerSettings") {
            id = "com.marvinformatics.jackson-transformer.settings"
            implementationClass = "com.marvinformatics.jackson.transformer.gradle.JacksonTransformerSettingsPlugin"
            displayName = "Jackson Transformer (settings)"
            description = "Applies the Jackson Transformer plugin to every project that uses Jackson."
            tags = listOf("jackson", "jackson3", "bytecode", "migration")
        }
    }
}
