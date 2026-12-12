plugins {
    id("com.android.application")
}

android {
    namespace = "com.stockmaster"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.stockmaster"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
}

dependencies {
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
}

val syncStockMasterPage by tasks.registering(Copy::class) {
    from(rootProject.file("../index.html"))
    into(layout.projectDirectory.dir("src/main/assets"))
    rename { "index.html" }
}

tasks.named("preBuild").configure {
    dependsOn(syncStockMasterPage)
}
