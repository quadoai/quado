// Quado's model, as a Play asset pack.
//
// Play caps an app's own download at 200 MB and the model alone is ~720 MB, so it travels in
// this pack instead. "install-time" means Play installs it together with the app — nothing to
// wait for, nothing to request — and the app reads it through `context.assets` exactly as it
// did when the model sat inside the APK. Direct downloads get one universal APK built from the
// bundle (scripts/ship.sh), which folds the pack back in.
plugins {
    id("com.android.asset-pack")
}

assetPack {
    packName.set("modelpack")
    dynamicDelivery {
        deliveryType.set("install-time")
    }
}

// The model is far too big for git; it lives beside the project and is copied in at build time.
val modelVersion = providers.gradleProperty("quado.model").get()
val modelSource = rootProject.file("../quado-core-$modelVersion-q4_0.gguf")
val earsSource = rootProject.file("../quado-ears-en")
val copyModel by tasks.registering(Sync::class) {  // Sync: an old model left in assets would ship too
    description = "Copies the assistant model beside the project into this asset pack."
    // The model's terms require a "Notice" file to go wherever the model goes.
    from(rootProject.file("shared/src/jvmMain/resources/licences/NOTICE.txt"))
    // The version is in the name, so LocalModel unpacks a new model even when it is the same size.
    from(modelSource) { rename { "quado-core-$modelVersion.gguf" } }
    // Quado's own ears: the small offline English speech model, beside the project like the
    // assistant model. Phones with no speech recognition of their own (GrapheneOS) listen with it.
    from(earsSource) { into("quado-ears") }
    into(layout.projectDirectory.dir("src/main/assets"))
    doFirst {
        require(modelSource.exists()) { "Assistant model not found at ${modelSource.absolutePath}" }
        require(earsSource.resolve("uuid").exists()) { "Speech model not found at ${earsSource.absolutePath}" }
    }
}
tasks.matching { it.name != "copyModel" && it.name != "clean" }.configureEach { dependsOn(copyModel) }
