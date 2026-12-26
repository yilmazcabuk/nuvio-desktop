const { after, before, test } = require("node:test");
const assert = require("node:assert/strict");
const { pathToFileURL } = require("node:url");
const { resolve } = require("node:path");
const playwright = require("playwright-core");

const controls = pathToFileURL(resolve(__dirname, "../../desktopMain/resources/player-ui/controls.html")).href;
let browser;

before(async () => {
  browser = await playwright[process.env.PLAYER_BROWSER || "chromium"].launch({
    executablePath: process.env.PLAYER_EXECUTABLE,
  });
});

after(() => browser?.close());

async function player(t, options) {
  const page = await browser.newPage(options);
  t.after(() => page.close());
  page.setDefaultTimeout(3000);
  await page.clock.install();
  await page.addInitScript(() => {
    window.events = [];
    window.chrome ??= {};
    window.chrome.webview = { postMessage: message => window.events.push(message) };
  });
  await page.goto(controls);
  await page.evaluate(() => {
    window.playerControls({ controlsVisible: true, holdToSpeedEnabled: true });
    window.playerUpdate({ duration: 100, position: 30, paused: false, volumeLevel: 0.5 });
    window.events.length = 0;
  });
  return page;
}

const hidden = page => page.locator("#playerRoot").evaluate(el => el.classList.contains("chrome-hidden"));
const commands = page => page.evaluate(() => window.events.splice(0).map(e => e.type)
  .filter(type => type !== "keepChromeVisible" && type !== "cursorActivity"));

test("progress keeps the last tracks, selection changes and removals replace them", async t => {
  const page = await player(t);
  await page.evaluate(() => {
    window.playerUpdate({ duration: 100, position: 30, paused: true,
      audioTracks: [{ id: "3", selected: true }, { id: "8" }], subtitleTracks: [{ index: 4 }] });
    window.playerUpdate({ duration: 100, position: 31, paused: true });
  });
  await page.keyboard.press("b");
  await page.keyboard.press("v");
  const selections = () => page.evaluate(() => window.events.splice(0).filter(e => e.type.startsWith("select")));
  assert.deepEqual(await selections(), [
    { type: "selectAudioTrack", value: 8 }, { type: "selectBuiltInSubtitleTrack", value: 4 },
  ]);
  await page.evaluate(() => window.playerUpdate({ duration: 100, position: 31, paused: true,
    audioTracks: [{ id: "3" }, { id: "8", selected: true }], subtitleTracks: [] }));
  await page.keyboard.press("b");
  await page.keyboard.press("v");
  assert.deepEqual(await selections(), [{ type: "selectAudioTrack", value: 3 }]);
  await page.evaluate(() => window.playerUpdate({ duration: 100, position: 31, paused: true, audioTracks: [] }));
  await page.keyboard.press("b");
  assert.deepEqual(await selections(), []);
});

test("the wheel adjusts volume off the timeline and seeks over it or with shift", async t => {
  const page = await player(t);
  for (const selector of ["#volumeSlider", "#volumeButton", "#playerRoot"]) {
    await page.dispatchEvent(selector, "wheel", { deltaY: 100 });
    assert.deepEqual(await commands(page), ["volumeChange"]);
  }
  await page.dispatchEvent("#seek", "wheel", { deltaY: 100 });
  await page.dispatchEvent("#playerRoot", "wheel", { deltaY: 100, shiftKey: true });
  assert.deepEqual(await commands(page), ["scrubFinish", "scrubFinish"]);
  await page.dispatchEvent("#playerRoot", "wheel", { deltaX: 4, deltaY: 0.5 });
  await page.dispatchEvent("#playerRoot", "wheel", { deltaY: 3, ctrlKey: true });
  assert.deepEqual(await commands(page), []);
});

test("motion reveals idle controls immediately and restarts the timer over video", async t => {
  const page = await player(t);
  await page.clock.runFor(3600);
  assert.equal(await hidden(page), true);
  await page.mouse.move(600, 320);
  assert.equal(await hidden(page), false);
  await page.clock.runFor(3000);
  await page.mouse.move(650, 330);
  await page.clock.runFor(900);
  assert.equal(await hidden(page), false);
  await page.clock.runFor(2800);
  assert.equal(await hidden(page), true);
});

test("pointer hover holds controls until the pointer leaves the button", async t => {
  const page = await player(t);
  await page.click("#volumeButton");
  await page.clock.runFor(3600);
  assert.equal(await hidden(page), false);
  await page.mouse.move(500, 300);
  await page.clock.runFor(3600);
  assert.equal(await hidden(page), true);
});

test("arrow keys adjust a focused volume slider without seeking", async t => {
  const page = await player(t);
  await page.focus("#volumeSlider");
  await page.keyboard.press("ArrowRight");
  assert.deepEqual(await commands(page), ["volumeChange"]);
  await page.focus("#playerRoot");
  await page.keyboard.press("ArrowRight");
  assert.deepEqual(await commands(page), ["keyboardSeekForward"]);
});

test("external player handoff is available only on supported streams", async t => {
  const page = await player(t);
  const external = page.locator("#externalPlayerButton");
  assert.equal(await external.isVisible(), false);
  await page.evaluate(() => window.playerControls({ showExternalPlayer: true, externalPlayerLabel: "Open in VLC" }));
  assert.equal(await external.getAttribute("aria-label"), "Open in VLC");
  assert.equal(await external.getAttribute("title"), "Open in VLC");
  await external.click();
  assert.deepEqual(await commands(page), ["external"]);
  await page.evaluate(() => window.playerControls({ showExternalPlayer: false }));
  assert.equal(await external.isVisible(), false);
});

test("space activates a focused button without also toggling playback", async t => {
  const page = await player(t);
  await page.focus("#volumeButton");
  await page.keyboard.press("Space");
  assert.deepEqual(await commands(page), ["volumeChangeTemporary"]);
  await page.focus("#playerRoot");
  await page.keyboard.press("Space");
  assert.deepEqual(await commands(page), ["setPlaybackStateQuiet"]);
});

test("space resumes paused Windows playback after a timeline click", async t => {
  const page = await player(t);
  await page.evaluate(() => window.playerUpdate({ duration: 100, position: 30, paused: true }));
  const seek = page.locator("#seek");
  await seek.click();
  assert.deepEqual(await commands(page), ["scrubChange", "scrubFinish"]);
  assert.equal(await page.evaluate(() => document.activeElement.id), "seek");
  await page.keyboard.press("Space");
  assert.deepEqual(await commands(page), ["setPlaybackStateQuiet"]);
  await seek.focus();
  await seek.dispatchEvent("keydown", { key: " ", code: "" });
  await seek.dispatchEvent("keyup", { key: " ", code: "" });
  assert.deepEqual(await commands(page), ["setPlaybackStateQuiet"]);
});

test("the first touch reveals hidden controls without pausing playback", async t => {
  const page = await player(t, { hasTouch: true });
  await page.clock.runFor(3600);
  assert.equal(await hidden(page), true);
  await commands(page);
  await page.touchscreen.tap(540, 300);
  await page.clock.runFor(300);
  assert.equal(await hidden(page), false);
  assert.deepEqual(await commands(page), []);
  await page.touchscreen.tap(700, 300);
  await page.clock.runFor(300);
  assert.deepEqual(await commands(page), ["setPlaybackStateQuiet"]);
});

test("Tab reveals video controls and holds them while keyboard focus is inside", async t => {
  const page = await player(t);
  await page.clock.runFor(3600);
  await page.keyboard.press("Tab");
  assert.equal(await hidden(page), false);
  await page.focus("#volumeSlider");
  await page.clock.runFor(3600);
  assert.equal(await hidden(page), false);
  await page.focus("#playerRoot");
  await page.clock.runFor(3600);
  assert.equal(await hidden(page), true);
});

test("Space restores the original speed on release or focus loss", async t => {
  const page = await player(t);
  for (const blur of [false, true]) {
    await page.keyboard.down("Space");
    await page.clock.runFor(300);
    if (blur) await page.evaluate(() => window.dispatchEvent(new Event("blur")));
    await page.keyboard.up("Space");
    assert.deepEqual(await page.evaluate(() => window.events.splice(0)
      .filter(event => event.type === "setPlaybackSpeed" || event.type === "setPlaybackStateQuiet")
      .map(event => [event.type, event.value])), [["setPlaybackSpeed", 2], ["setPlaybackSpeed", 1]]);
  }
});

test("the wheel leaves scrolling inside player menus alone", async t => {
  const page = await player(t);
  await page.keyboard.press("a");
  await commands(page);
  await page.dispatchEvent("#audioTrackList", "wheel", { deltaY: 100 });
  assert.deepEqual(await commands(page), []);
});

test("reduced motion preserves the skip and pause interaction windows", async t => {
  const page = await player(t, { reducedMotion: "reduce" });
  await page.evaluate(() => window.playerControls({
    controlsVisible: false, skipPromptVisible: true, skipPromptLabel: "Skip intro",
    skipPromptStartMs: 0, skipPromptEndMs: 60000,
  }));
  const skip = page.locator("#skipPrompt");
  await page.clock.fastForward(9000);
  assert.equal(await skip.getAttribute("aria-hidden"), "false");
  assert.equal(await skip.evaluate(el => getComputedStyle(el).pointerEvents), "auto");
  assert.equal(await page.locator(".skip-progress-track").isVisible(), false);
  await page.clock.fastForward(1500);
  assert.equal(await skip.getAttribute("aria-hidden"), "true");

  await page.evaluate(() => {
    window.playerControls({ skipPromptVisible: false, pauseOverlayEnabled: true, title: "Test" });
    window.playerUpdate({ duration: 100, position: 30, paused: true });
  });
  const pause = page.locator("#pauseMetadataOverlay");
  await page.clock.fastForward(4000);
  assert.equal(await pause.getAttribute("aria-hidden"), "true");
  await page.clock.fastForward(1500);
  assert.equal(await pause.getAttribute("aria-hidden"), "false");
});

test("in-app reduced motion keeps parental guide text readable for five seconds", async t => {
  const page = await player(t);
  await page.evaluate(() => window.playerControls({
    reduceMotion: true, showParentalGuide: true, parentalWarnings: [{ label: "Language", severity: "Mild" }],
  }));
  await page.clock.fastForward(4000);
  assert.equal(await page.locator(".parental-guide-row.visible").count(), 1);
  assert.equal((await commands(page)).includes("parentalGuideComplete"), false);
  await page.clock.fastForward(1500);
  assert.equal(await page.locator("#parentalGuide").getAttribute("aria-hidden"), "true");
  assert.equal((await commands(page)).includes("parentalGuideComplete"), true);
});

test("overlay motion follows the live system setting and the app override", async t => {
  const page = await player(t, { reducedMotion: "no-preference" });
  const motion = () => page.evaluate(() => [
    getComputedStyle(document.querySelector("#openingTitle")).animationName,
    getComputedStyle(document.querySelector("#openingLogoBase")).animationName,
    getComputedStyle(document.querySelector("#partyTabIndicator")).transitionDuration,
  ]);
  const original = await motion();
  assert.equal(original[0], "opening-logo-pulse");
  await page.evaluate(() => window.playerControls({ reduceMotion: true }));
  assert.deepEqual(await motion(), ["none", "none", "0s"]);
  await page.evaluate(() => window.playerControls({ reduceMotion: null }));
  assert.deepEqual(await motion(), original);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.waitForFunction(() => window.nuvioReducedMotion);
  assert.deepEqual(await motion(), ["none", "none", "0s"]);
});

test("seek preview tracks pointer, keyboard and drag without seeking on hover", async t => {
  const page = await player(t);
  await page.evaluate(() => window.playerControls({
    chapters: [{ startMs: 0, title: "Opening" }, { startMs: 60000, title: "Finale" }],
  }));
  const seek = page.locator("#seek");
  const box = await seek.boundingBox();
  await page.mouse.move(box.x + box.width * .755, box.y + box.height / 2);
  assert.equal(await page.locator("#seekTime").textContent(), "01:15");
  assert.equal(await page.locator("#seekChapter").textContent(), "Finale");
  assert.equal(await seek.inputValue(), "300");
  assert.deepEqual(await commands(page), []);
  await page.mouse.move(100, 100);
  await seek.focus();
  assert.equal(await page.locator("#seekTime").textContent(), "00:30");
  assert.equal(await page.locator("#seekChapter").textContent(), "Opening");
  await page.evaluate(() => window.playerControls({ chapterTitleEnabled: false }));
  assert.equal(await page.locator("#seekChapter").isVisible(), false);
  await seek.evaluate(el => {
    el.value = 850;
    el.dispatchEvent(new Event("input"));
  });
  assert.equal(await page.locator("#seekTime").textContent(), "01:25");
  await seek.dispatchEvent("change");
  assert.deepEqual(await commands(page), ["scrubChange", "scrubFinish"]);
});

test("loading text animates once on change and stops when motion is reduced", async t => {
  const page = await player(t, { reducedMotion: "no-preference" });
  const result = await page.evaluate(() => {
    window.playerUpdate({ duration: 0, loading: true });
    window.playerControls({ showOpeningOverlay: true, openingMessage: "Connecting" });
    window.playerControls({ openingMessage: "Preparing subtitles" });
    const message = document.querySelector("#openingMessage");
    const [started] = message.getAnimations();
    window.playerControls({ openingProgress: .1 });
    const unchanged = started && started === message.getAnimations()[0];
    window.playerControls({ reduceMotion: true, openingMessage: "Preparing video" });
    return [unchanged, message.textContent, message.getAnimations().length];
  });
  assert.deepEqual(result, [true, "Preparing video", 0]);
});

test("late sources keep the scroll position and do not restart the group fade", async t => {
  const page = await player(t, { reducedMotion: "no-preference" });
  await page.evaluate(() => window.playerControls({ sourceIsLoading: true, sourceItems: [] }));
  await page.keyboard.press("q");
  await page.clock.runFor(300);
  const result = await page.evaluate(() => {
    const list = document.querySelector("#sourceList");
    const items = Array.from({ length: 40 }, (_, index) => ({ label: "Stream " + index, index }));
    window.playerControls({ sourceItems: items });
    const [fade] = list.getAnimations();
    list.scrollTop = 600;
    window.playerControls({ sourceItems: [...items, { label: "Late stream", index: 40 }] });
    return [!!fade, list.getAnimations().length, list.getAnimations()[0] === fade, list.scrollTop];
  });
  assert.deepEqual(result, [true, 1, true, 600]);
});

test("episode stream results recover after a refresh with identical sources", async t => {
  const page = await player(t);
  await page.evaluate(() => {
    const items = [{ label: "HD", index: 2 }];
    window.playerControls({ episodeStreamsVisible: true, episodeStreamItems: items });
    window.playerControls({ episodeStreamsIsLoading: true, episodeStreamItems: [] });
    window.playerControls({ episodeStreamsIsLoading: false, episodeStreamItems: items });
  });
  assert.equal(await page.locator("#episodeStreamList .stream-name").textContent(), "HD");
});
