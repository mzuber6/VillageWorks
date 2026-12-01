plugins {
    id("net.fabricmc.fabric-loom") version "1.17.2"
    `maven-publish`
}

group = "io.github.mzuber"
version = "0.5.4-preview.2"

base {
    archivesName.set("village-works")
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:0.158.0+26.2")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "minecraft_version" to project.property("minecraft_version"),
        "loader_version" to project.property("loader_version")
    )

    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}

val regressionTest = tasks.register<JavaExec>("regressionTest") {
    dependsOn(tasks.testClasses)
    classpath = files(sourceSets["test"].output, sourceSets["main"].output)
    mainClass.set("io.github.mzuber.villageworks.CoreTest")
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
}
val dialogTest = tasks.register<JavaExec>("dialogTest") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.mzuber.villageworks.DialogTest")
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
}
val planningTest = tasks.register<JavaExec>("planningTest") {
    dependsOn(tasks.testClasses)
    classpath = files(sourceSets["test"].output, sourceSets["main"].output)
    mainClass.set("io.github.mzuber.villageworks.PlanningTest")
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
}
val employmentTest = tasks.register<JavaExec>("employmentTest") {
    dependsOn(tasks.testClasses)
    classpath = files(sourceSets["test"].output, sourceSets["main"].output)
    mainClass.set("io.github.mzuber.villageworks.EmploymentTest")
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
}
val waterTravelTest = tasks.register<JavaExec>("waterTravelTest") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.mzuber.villageworks.WaterTravelTest")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
}
val constructionTest = tasks.register<JavaExec>("constructionTest") {
    dependsOn(tasks.testClasses)
    classpath = files(sourceSets["test"].output, sourceSets["main"].output)
    mainClass.set("io.github.mzuber.villageworks.ConstructionTest")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
}
val crewConstructionTest = tasks.register<JavaExec>("crewConstructionTest") {
    dependsOn(tasks.testClasses)
    classpath = files(sourceSets["test"].output, sourceSets["main"].output)
    mainClass.set("io.github.mzuber.villageworks.CrewConstructionTest")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
}
val lightingTest = tasks.register<JavaExec>("lightingTest") {
    dependsOn(tasks.testClasses)
    classpath = files(sourceSets["test"].output, sourceSets["main"].output)
    mainClass.set("io.github.mzuber.villageworks.LightingTest")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
}
val gradeFeaturesTest = tasks.register<JavaExec>("gradeFeaturesTest") {
    dependsOn(tasks.testClasses)
    classpath = files(sourceSets["test"].output, sourceSets["main"].output)
    mainClass.set("io.github.mzuber.villageworks.GradeFeaturesTest")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
}
tasks.check { dependsOn(regressionTest, dialogTest, planningTest, employmentTest, waterTravelTest, constructionTest, crewConstructionTest, lightingTest, gradeFeaturesTest) }

// Regression checks use the standalone runner above; no test framework is needed.
tasks.test { enabled = false }
