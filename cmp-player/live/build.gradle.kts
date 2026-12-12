// EXPERIMENTAL — refract's live mode (see README.md). Included only with -Prefract.live.
//
// It plays a deck's component JSON (`refract.py --json`) as one composition through rc-players'
// creation API, so it needs rc-players with `RcVersionTransition`: until that is released, publish
// a snapshot from an rc-players checkout and point this at it:
//
//   (cd rc-players && ./gradlew :rc-creation-bridge:publishToMavenLocal \
//       :rc-player-compose:publishToMavenLocal …)      # see README.md for the full list
//   ./gradlew -Prefract.live -Prefract.rcPlayersVersion=4.11.1-SNAPSHOT :live:run --args=…
// The Kotlin and Compose plugins are on the classpath already, at the root project's versions.
plugins {
  id("org.jetbrains.kotlin.jvm")
  id("org.jetbrains.kotlin.plugin.compose")
  id("org.jetbrains.compose")
  application
}

val rcPlayers = providers.gradleProperty("refract.rcPlayersVersion").getOrElse("4.11.1-SNAPSHOT")

repositories {
  mavenLocal { content { includeGroup("ee.schimke.composeai") } }
  mavenCentral()
  google()
}

kotlin { jvmToolchain(21) }

dependencies {
  // The deck outline (out/deck.json), shared with the main player.
  implementation(project(":"))
  implementation("ee.schimke.composeai:rc-creation-bridge:$rcPlayers")
  implementation("ee.schimke.composeai:rc-player-compose:$rcPlayers")
  // The second variant (EditedTransition.kt): the transition written into the document.
  implementation("ee.schimke.composeai:rc-player-edit:$rcPlayers")
  implementation(compose.desktop.currentOs)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlinx.coroutines.swing)
  testImplementation(kotlin("test"))
}

application { mainClass = "refract.cmpplayer.live.LiveMainKt" }

tasks.test {
  // The example deck's slides carry a full-slide shader and bitmaps; combining two holds both.
  maxHeapSize = "2g"
  systemProperty("refract.root", providers.gradleProperty("refract.root").getOrElse(rootDir.parentFile.absolutePath))
  systemProperty("render.dir", layout.buildDirectory.dir("live-render").get().asFile.absolutePath)
}

// The edited variant (EditedMain.kt): each slide change written into one document by rc-players'
// edit library, from the deck's compiled slides.
tasks.register<JavaExec>("runEdited") {
  group = "application"
  mainClass = "refract.cmpplayer.live.EditedMainKt"
  classpath = sourceSets["main"].runtimeClasspath
}
