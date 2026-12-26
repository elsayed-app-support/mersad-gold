import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) FileInputStream(f).use { load(it) }
}

android {
    namespace = "com.mersad.gold"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mersad.gold"
        minSdk = 24
        targetSdk = 36
        versionCode = 16
        versionName = "3.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resourceConfigurations += listOf("ar", "en")
    }

    signingConfigs {
        create("release") {
            if (keystoreProps.getProperty("storeFile") != null) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreProps.getProperty("storeFile") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
        viewBinding = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        // Robolectric على SDK 34 مع ٣٠٠+ اختبار بيخلص الـ 512M الافتراضية في CI.
        // المهم هنا forkEvery قبل رقم الهيب: الذاكرة بتتراكم جوّه نفس الـ JVM مع كل
        // Activity/شاشة جديدة (Robolectric sandbox + رسومات)، فرفع السقف بس بيأجّل
        // الانهيار — وأول ما الـ GC يفضل يلف، الشغل بيبطأ لحد ما الـ job يتلغي بالمهلة
        // (ده اللي حصل فعلًا: OutOfMemoryError وبعدها تعليق لحد ٢٠ دقيقة).
        // إعادة تشغيل الـ JVM كل 50 كلاس بترجّع الذاكرة للنظام، فالقمة تفضل محدودة
        // مهما كبر عدد الاختبارات. الهيب 3g مساحة تنفّس للكلاس الواحد، مش حل للتراكم.
        unitTests.all {
            it.maxHeapSize = "3g"
            it.jvmArgs("-XX:MaxMetaspaceSize=1g")
            it.forkEvery = 50L
        }
    }
    androidResources {
        noCompress += listOf("traineddata")
    }
    packaging {
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("com.google.android.material:material:1.11.0")
    implementation("com.rmtheis:tess-two:9.1.0")

    // شاشة التصوير (المرحلة ٣): CameraX — مواصفة capture-spec §11-١ بتقول PreviewView + ImageCapture
    // وممنوع camera2 خام.
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.5.0")
}
