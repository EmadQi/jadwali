plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// رقم النسخة = عدد الـ commits (يزيد دائماً، وأكبر من رقم التطبيق القديم 1.0.x)
val code = (System.getenv("VERSION_CODE") ?: "1").toInt()
// نسخة التبديل: تتثبت فوق التطبيق القديم (نفس معرّفه) وتاخذ بياناته. بدونها: نسخة التجربة جنبه
val switchOver = System.getenv("JADWALI_SWITCH") == "true"
val keystorePath: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "io.github.emadqi.jadwali"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // نسخة التجربة لها معرّف مختلف عشان تتثبت جنب التطبيق الحالي بدون ما تلمسه (شوف data/Switch.kt)
        applicationId = if (switchOver) "io.github.emadqi.jadwali" else "io.github.emadqi.jadwali.next"
        resValue("string", "app_name", if (switchOver) "جدولي" else "جدولي الجديد")
        minSdk = 26
        targetSdk = 37
        versionCode = code
        versionName = "2.0.$code"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "jadwali"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // يصغّر الملف (R8). الاختبار على المحاكي يشغّل نسخة release نفسها عشان نتأكد إنه ما كسر شي
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; resValues = true }
    testOptions { unitTests.isReturnDefaultValues = true }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // قراءة علبة الدواء داخل الجوال: النماذج من خدمات قوقل، عشان حجم التطبيق يبقى صغير (نفس نسخ التطبيق القديم)
    implementation("com.google.android.gms:play-services-mlkit-barcode-scanning:18.3.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // قراءات الساعة (قراءة بس)
    implementation("androidx.health.connect:connect-client:1.1.0")
    constraints {
        implementation("com.google.guava:guava:33.7.2-android") { because("GHSA-xxph-c9ww-hj94") }
    }

    // اختبارات على الكمبيوتر: org.json الحقيقي (نسخة أندرويد فاضية خارج الجوال)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
