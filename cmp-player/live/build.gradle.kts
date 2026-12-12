// EXPERIMENTAL — refract's live mode (see README.md). Included only with -Prefract.live.
//
// It plays a deck's component JSON (`refract.py --json`) as one composition through rc-players'
// creation API (`RcVersionTransition`, from rc-players 4.12.0): rc-player-compose at the main
// player's version, rc-creation-bridge and rc-player-edit at `rc-live`, the release that
// last published them. `-Prefract.rcPlayersVersion=…` tries another for all three, a snapshot
// published to mavenLocal from an rc-players checkout included.
// The Kotlin and Compose plugins are on the classpath already, at the root project's versions.
plugins {
  id("org.jetbrains.kotlin.jvm")
  id("org.jetbrains.kotlin.plugin.compose")
  id("org.jetbrains.compose")
  application
}

val rcPlayersOverride = providers.gradleProperty("refract.rcPlayersVersion").orNull
val rcPlayers = rcPlayersOverride ?: libs.versions.rc.players.get()
val rcPlayersLive = rcPlayersOverride ?: libs.versions.rc.live.get()

repositories {
  // Only for a version asked for by name: a stale local snapshot never shadows the release.
  if (rcPlayersOverride != null) mavenLocal { content { includeGroup("ee.schimke.composeai") } }
  mavenCentral()
  google()
}

kotlin { jvmToolchain(21) }

dependencies {
  // The deck outline (out/deck.json), shared with the main player.
  implementation(project(":"))
  implementation("ee.schimke.composeai:rc-creation-bridge:$rcPlayersLive")
  implementation("ee.schimke.composeai:rc-player-compose:$rcPlayers")
  // The second variant (EditedTransition.kt): the transition written into the document.
  implementation("ee.schimke.composeai:rc-player-edit:$rcPlayersLive")
  implementation(compose.desktop.currentOs)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlinx.coroutines.swing)
  testImplementation(kotlin("test"))
}

application { mainClass = "refract.cmpplayer.live.LiveMainKt" }

tasks.test {
  // The render tests hold many full-slide frames of the example decks at once.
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
