// refract's Compose Multiplatform player: a deck's `out/` played with rc-players' RcComposePlayer.
//
//   ./gradlew run --args="../examples/deck"            present a deck (its out/ must be built)
//   ./gradlew run --args="../examples/deck --presenter"
//   ./gradlew run --args="../examples/deck --images /tmp/png"   one PNG per slide, then exit
//
// The deck model, navigation and slide layout are common code; the desktop entry point, the
// file system and the headless export live in jvmMain.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.compose)
}

kotlin {
  jvmToolchain(21)
  jvm()

  sourceSets {
    commonMain.dependencies {
      implementation(libs.rc.player.compose)
      implementation(compose.runtime)
      implementation(compose.foundation)
      implementation(compose.ui)
      implementation(libs.kotlinx.serialization.json)
    }
    jvmMain.dependencies {
      implementation(compose.desktop.currentOs)
      implementation(libs.kotlinx.coroutines.swing)
    }
    jvmTest.dependencies {
      implementation(kotlin("test"))
      implementation(compose.desktop.uiTestJUnit4)
    }
  }
}

compose.desktop {
  application {
    mainClass = "refract.cmpplayer.MainKt"
    nativeDistributions {
      targetFormats(TargetFormat.Dmg, TargetFormat.Deb, TargetFormat.Msi)
      packageName = "refract-cmp-player"
      packageVersion = "1.0.0"
    }
  }
}

tasks.withType<Test>().configureEach {
  // DeckRenderTest renders the example decks here, to look at.
  systemProperty("refract.root", rootDir.parentFile.absolutePath)
  systemProperty("render.dir", layout.buildDirectory.dir("render").get().asFile.absolutePath)
}
