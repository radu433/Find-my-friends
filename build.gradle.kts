plugins {
    id("com.android.application") version "9.5.3" apply false
}

// Desktop-ul e sincronizat cu iCloud, care face copii "fisier 2" in build/ si strica compilarea.
// iCloud ignora folderele terminate in .nosync, asa ca build-ul se face acolo.
allprojects {
    layout.buildDirectory.set(layout.projectDirectory.dir("build.nosync"))
}
