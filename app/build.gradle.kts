plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.abdulsamad.smix"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.abdulsamad.smix"
        minSdk = 24
        targetSdk = 37
        versionCode = 47
        versionName = "2.3"
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    val store = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
    if (store != null) {
        signingConfigs.create("owner") {
            storeFile = file(store)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "smix-release"
            keyPassword = System.getenv("KEY_PASSWORD") ?: storePassword
        }
    }
    buildTypes {
        release {
            if (store != null) signingConfig = signingConfigs.getByName("owner")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
        }
        debug { applicationIdSuffix = ".dev" }
    }
    packaging.resources.excludes += setOf("META-INF/INDEX.LIST", "META-INF/DEPENDENCIES", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
}
dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation("com.google.android.gms:play-services-auth:21.4.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.foundation:foundation:1.13.0")
    implementation("androidx.compose.ui:ui:1.13.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.3")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.3")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.3")
    implementation("com.github.MetrolistGroup.innertubex:innertubex:811bc6c29eae2a257469844bd02424c6d2d136d3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "1500m"
    jvmArgs("--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow")
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}

// Ship the precise editable project, including third party source notices, without any credentials.
val embeddedSource = tasks.register<Zip>("embeddedSource") {
    archiveFileName.set("SMIX-Source.zip")
    destinationDirectory.set(layout.buildDirectory.dir("embedded"))
    from(rootProject.projectDir) {
        include("*.gradle.kts", "gradle.properties", "gradlew", "gradlew.bat", "gradle/wrapper/**", "LICENSE", "NOTICE.md", "README.md", "DESIGN.md", "VERIFY.md", ".editorconfig", ".gitignore", "mark.svg", "sources/*.tar.gz", "app/build.gradle.kts", "app/rules.pro", "app/src/**")
        exclude("**/*.jks", "**/*.p12", "**/*.keystore", "**/local.properties", "**/.env")
    }
}
android.sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("embedded").get().asFile)
tasks.named("preBuild").configure { dependsOn(embeddedSource) }
