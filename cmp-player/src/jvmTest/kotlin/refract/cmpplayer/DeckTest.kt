package refract.cmpplayer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeckTest {
  private val manifest =
    """
    {"version":1,"deck":"talk","width":1920,"height":1080,"slides":[
      {"index":0,"file":"01_title.rc","type":"title","title":"","notes":false},
      {"index":1,"file":"02_part_one.rc","type":"section","title":"Part one","section":1},
      {"index":2,"file":"03_a.rc","type":"content","title":"A","notes":true},
      {"index":3,"file":"04_b.rc","type":"content","title":"B"},
      {"index":4,"file":"05_part_two.rc","type":"section","title":"Part two","section":2},
      {"index":5,"file":"06_c.rc","type":"content","title":"C","future":{"x":1}}
    ]}
    """

  @Test
  fun parsesTheManifest() {
    val deck = Deck.parse(manifest)
    assertEquals("talk", deck.name)
    assertEquals(1920 to 1080, deck.width to deck.height)
    assertEquals(listOf("Title", "Part one", "A", "B", "Part two", "C"), deck.slides.map { it.title })
    assertEquals(listOf(0, 1, 1, 1, 2, 2), deck.slides.map { it.inSection })
    assertEquals(listOf(false, false, true, false, false, false), deck.slides.map { it.hasNotes })
  }

  @Test
  fun fallsBackToFilenames() {
    val deck = Deck.fromFiles(listOf("02_b_side.rc", "deck.json", "01_a.rc", "x.rc.notes"))
    assertEquals(listOf("01_a.rc", "02_b_side.rc"), deck.slides.map { it.file })
    assertEquals(listOf("A", "B side"), deck.slides.map { it.title })
    assertEquals(Deck.DEFAULT_WIDTH, deck.width)
  }

  @Test
  fun navigates() {
    val state = DeckState(Deck.parse(manifest))
    state.next()
    assertEquals(1 to 1, state.index to state.direction)
    state.nextSection()
    assertEquals(4, state.index)
    state.next()
    state.previousSection() // from inside part two: to its own heading
    assertEquals(4, state.index)
    state.previousSection()
    assertEquals(1, state.index)
    state.previous()
    assertEquals(0 to -1, state.index to state.direction)
    state.previous()
    assertEquals(0, state.index)
    state.goTo(99)
    assertEquals(5 to 0, state.index to state.direction)
    state.reload(Deck.fromFiles(listOf("01_a.rc", "02_b.rc")))
    assertEquals(1, state.index)
  }

  @Test
  fun theTalkTimerStartsWithTheTalkNotThePresenter() {
    val state = DeckState(Deck.parse(manifest))
    val talk = state.talk
    state.next()
    Thread.sleep(1100)
    // No presenter view ever composed: the timer is the deck state's, running since slide 2.
    assertTrue(state.talk === talk && talk.elapsedSeconds() >= 1)
    talk.reset()
    assertEquals(0, talk.elapsedSeconds())
  }

  @Test
  fun aSingleSlideKeepsItsDecksDesignSize() {
    val rc = java.io.File(System.getProperty("refract.root") ?: "..", "examples/deck/out/01_title.rc")
    org.junit.Assume.assumeTrue(rc.isFile)
    val dir = kotlin.io.path.createTempDirectory("single").toFile()
    try {
      val slide = java.io.File(dir, "01_title.rc").also { rc.copyTo(it) }
      // No manifest: the document's header says (json2rc writes the deck's size there).
      val fromHeader = kotlinx.coroutines.runBlocking { FileDeckSource(slide).deck() }
      assertEquals(1600 to 900, fromHeader.width to fromHeader.height)
      // A manifest beside it wins.
      java.io.File(dir, "deck.json").writeText("""{"width": 1080, "height": 1080, "slides": []}""")
      val fromManifest = kotlinx.coroutines.runBlocking { FileDeckSource(slide).deck() }
      assertEquals(1080 to 1080, fromManifest.width to fromManifest.height)
      assertEquals(listOf("01_title.rc"), fromManifest.slides.map { it.file })
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun formatsTime() {
    assertEquals("0:05", formatDuration(5))
    assertEquals("12:34", formatDuration(754))
    assertEquals("1:02:03", formatDuration(3723))
  }
}
