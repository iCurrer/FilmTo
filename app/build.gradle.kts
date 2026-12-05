plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.filmto.app"
    // Compose BOM 2026.04 起的 androidx 依赖要求 compileSdk >= 37；
    // targetSdk 保持 36，避免提前接受 Android 17 的运行时行为变更。
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.filmto.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 正式签名配置在发布阶段接入，当前留空走 debug 签名
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // 单元测试使用纯 JVM，不做 Android 资源依赖
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.coil.compose)
    implementation(libs.androidx.exifinterface)

    // 毛玻璃：只给 Dock 用（DESIGN_BASELINE §6）。模块拆分的意义就是别把 glass 一起拖进来。
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.haze.glass)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    // 搜索（D49）的状态流用 debounce 做输入节流，需要虚拟时间才能测"敲字时不查库"。
    // 这不是运行时依赖：只在 debugUnitTest 的 classpath 上
    testImplementation(libs.junit.coroutines)
    // Robolectric（D52）：只为"实际渲染一个 Composable 并看像素"这件事。
    // 项目原先刻意不引它（`ARCHITECTURE §6`），本轮反转是因为 Dock 连着两次
    // 出现只有真机才看得出的绘制缺陷（黑矩形 / 圆角丢失），而它们是**纯绘制**问题，
    // 恰恰是 Robolectric 的 nativeGraphics 能截到的。作用域严格限制在 `core/ui`
    // 的渲染测试，不拿它替代数据层单测
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

android {
    // Robolectric 要读 AndroidManifest 与资源，与 `testOptions` 绑定
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

ksp {
    // Room 在编译期把表结构导出到 app/schemas/，用于生成迁移测试、审查字段变更。
    // 已提交的历史 schema 文件不得覆盖或删除，否则无法验证旧版本的升级路径。
    arg("room.schemaLocation", "$projectDir/schemas")
}
