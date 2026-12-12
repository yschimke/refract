rootProject.name = "refract-cmp-player"

pluginManagement {
  repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
  }
}

dependencyResolutionManagement {
  repositories {
    mavenCentral()
    google()
  }
}

// Experimental, opt-in: `live/`, refract's slides composed with rc-players' Compose creation API
// and played as one live document whose slide changes animate (see live/README.md). It needs an
// rc-players build that is not released yet, so nothing else depends on it and a plain build
// leaves it out:
//
//   ./gradlew -Prefract.live :live:run --args="../examples/deck"
if (providers.gradleProperty("refract.live").isPresent) include(":live")
