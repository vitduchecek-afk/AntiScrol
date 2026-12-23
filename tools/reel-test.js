/*
 * Reels sent by a friend: only that one may be watched. Real touch gestures (CDP) on
 * stand-ins for the ways the site may show a reel, plus the change of view on the home page.
 *
 *   node tools/reel-test.js [path to another antiscrol.js]
 *
 * Like inject-test.js this proves the script's logic, not that the real site looks like this.
 */
const fs = require('fs');
const path = require('path');
const { chromium, devices } = require('playwright');

const root = path.join(__dirname, '..');
const script = fs.readFileSync(process.argv[2] || path.join(root, 'app/src/main/assets/antiscrol.js'), 'utf8');
const rules = JSON.parse(fs.readFileSync(path.join(root, 'docs/rules.json'), 'utf8'));
const ORIGIN = 'https://www.instagram.com';

function installBridge({ ui }) {
  const decide = (url) => {
    const p = new URL(url).pathname;
    if (p === '/') return 'allow:home';
    if (p.startsWith('/direct/')) return 'allow:direct';
    if (p.startsWith('/stories/')) return 'allow:stories';
    let m = /^\/(?:reel|p)\/([^/]+)/.exec(p);
    if (m) return 'allow:content:' + m[1];
    m = /^\/reels\/([^/]+)/.exec(p);
    if (m) return 'allow:reelsViewer:' + m[1];
    return 'block';
  };
  window.__tabs = [];
  window.AntiScrolBridge = {
    getConfig: () => JSON.stringify(ui), check: decide, commit: decide, blocked: () => {}, report: () => {},
    openTab: (url) => { window.__tabs.push(new URL(url).pathname); return true; },
  };
}

const VIDEO = 'style="display:block;width:100%;height:100%;object-fit:cover;background:#234"';
// A full-screen, scroll-snapping list of reels.
const snapViewer = (attrs) => `<div ${attrs} style="position:fixed;inset:0;z-index:5;background:#000">
  <div id="scroller" style="height:100%;overflow-y:scroll;scroll-snap-type:y mandatory">
  ${[1, 2, 3].map((i) => `<div style="height:100%;scroll-snap-align:start"><video id="v${i}" ${VIDEO}></video></div>`).join('')}
  </div></div>`;
// A viewer that moves the reels itself from touch events, without native scrolling.
const jsViewer = `<div role="dialog" id="js" style="position:fixed;inset:0;z-index:5;background:#000;overflow:hidden;touch-action:none">
  <div id="strip" style="height:300%">${[1, 2, 3].map((i) => `<div style="height:33.333%"><video id="v${i}" ${VIDEO}></video></div>`).join('')}</div></div>
  <script>(() => { let y0 = 0, idx = 0; const el = document.getElementById('js');
    window.__idx = () => idx;
    el.addEventListener('touchstart', (e) => { y0 = e.touches[0].clientY; });
    el.addEventListener('touchend', (e) => { const d = e.changedTouches[0].clientY - y0; if (d < -60) idx++; if (d > 60 && idx) idx--;
      document.getElementById('strip').style.transform = 'translateY(' + (-idx * 33.333) + '%)'; }); })()</script>`;
const page0 = (body) => `<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{margin:0;background:#fff}</style></head><body>${body}</body></html>`;

let failures = 0;
function check(name, ok, detail) {
  if (!ok) failures++;
  console.log((ok ? '  ok   ' : '  FAIL ') + name + (ok || detail === undefined ? '' : '  -> ' + JSON.stringify(detail)));
}

async function open(browser, url, body) {
  const context = await browser.newContext({ ...devices['Pixel 7'] });
  const page = await context.newPage();
  page.errors = [];
  page.on('pageerror', (e) => page.errors.push(String(e)));
  await page.route('**/*', (r) => r.fulfill({ status: 200, contentType: 'text/html', body: page0(body) }));
  await page.addInitScript(installBridge, { ui: rules.ui });
  await page.addInitScript(script);
  await page.goto(ORIGIN + url);
  await page.waitForTimeout(1200);
  page.cdp = await context.newCDPSession(page);
  return page;
}

async function swipe(page, x1, y1, x2, y2) {
  const send = (type, pts) => page.cdp.send('Input.dispatchTouchEvent', { type, touchPoints: pts });
  await send('touchStart', [{ x: x1, y: y1 }]);
  for (let i = 1; i <= 12; i++) {
    await send('touchMove', [{ x: x1 + ((x2 - x1) * i) / 12, y: y1 + ((y2 - y1) * i) / 12 }]);
    await page.waitForTimeout(12);
  }
  await send('touchEnd', []);
  await page.waitForTimeout(700);
}
const up = (page) => swipe(page, 200, 650, 200, 150);
const top = (page, id = 'scroller') => page.evaluate((i) => document.getElementById(i).scrollTop, id);

(async () => {
  const browser = await chromium.launch();

  for (const [name, url, attrs] of [
    ['reel in a window over the conversation (address stays /direct/...)', '/direct/t/1/', 'role="dialog"'],
    ['reel at /reel/AAA/', '/reel/AAA/', ''],
    ['reel at /reels/AAA/ inside a dialog', '/reels/AAA/', 'role="dialog"'],
  ]) {
    console.log(name);
    const page = await open(browser, url, snapViewer(attrs));
    await up(page); await up(page);
    check('swiping up does not reach the next reel', (await top(page)) < 5, await top(page));
    await page.evaluate(() => { const s = document.getElementById('scroller'); s.scrollTo({ top: s.clientHeight, behavior: 'smooth' }); });
    await page.waitForTimeout(1200);
    check('the page itself cannot move on to the next reel', (await top(page)) < 5, await top(page));
    check('no script errors', page.errors.length === 0, page.errors);
    await page.context().close();
  }

  console.log('viewer that handles swipes in its own code');
  {
    const page = await open(browser, '/direct/t/1/', jsViewer);
    await up(page);
    check('swiping up does not reach the next reel', (await page.evaluate(() => window.__idx())) === 0);
    await page.context().close();
  }

  console.log('what must keep working');
  {
    const comments = `<div id="comments" style="position:fixed;left:0;right:0;bottom:0;height:50%;overflow-y:auto;background:#fff;z-index:9">${'<p>comment</p>'.repeat(60)}</div>`;
    let page = await open(browser, '/reel/AAA/', snapViewer('') + comments);
    await swipe(page, 200, 800, 200, 500);
    check('comments over a reel scroll', (await top(page, 'comments')) > 50, await top(page, 'comments'));
    check('and the reel stays', (await top(page)) < 5, await top(page));
    await page.context().close();

    page = await open(browser, '/direct/t/1/', `<div id="thread" style="height:100vh;overflow-y:auto">${'<p>message</p>'.repeat(60)}<video style="width:230px;height:380px"></video>${'<p>message</p>'.repeat(60)}</div>`);
    await up(page); await up(page); await up(page);
    check('a conversation with a small video scrolls', (await top(page, 'thread')) > 700, await top(page, 'thread'));
    await page.context().close();

    page = await open(browser, '/p/AAA/', `<div style="height:3000px"><img style="width:100%;height:400px"></div>`);
    await up(page);
    check('a photo post with a long caption scrolls', (await page.evaluate(() => scrollY)) > 100);
    await page.context().close();

    page = await open(browser, '/direct/t/1/', `<div role="dialog" style="position:fixed;inset:0;background:#000"><div id="row" style="display:flex;height:100%;overflow-x:scroll;scroll-snap-type:x mandatory">${[1, 2].map(() => `<div style="flex:0 0 100%;scroll-snap-align:start"><video ${VIDEO}></video></div>`).join('')}</div></div>`);
    await swipe(page, 350, 400, 40, 410);
    check('swiping sideways between sent videos works', (await page.evaluate(() => document.getElementById('row').scrollLeft)) > 200);
    await page.context().close();
  }

  {
    let page = await open(browser, '/direct/t/1/', `<div id="thread" style="height:100vh;overflow-y:auto">${'<p>message</p>'.repeat(4)}<video style="width:230px;height:390px"></video>${'<p>message</p>'.repeat(60)}</div>`);
    await page.setViewportSize({ width: 412, height: 400 });   // the keyboard is open
    await page.evaluate(() => { document.getElementById('thread').scrollTop = 130; });
    await page.waitForTimeout(1200);
    await swipe(page, 200, 350, 200, 60);
    check('with the keyboard open a conversation with a video scrolls', (await top(page, 'thread')) > 250, await top(page, 'thread'));
    await page.context().close();

    page = await open(browser, '/reel/AAA/', snapViewer('') + '<button id="like" style="position:fixed;right:10px;bottom:200px;width:60px;height:60px;z-index:9" onclick="window.__liked=1">like</button>');
    const b = await page.evaluate(() => { const r = document.getElementById('like').getBoundingClientRect(); return { x: r.x + 30, y: r.y + 30 }; });
    await page.touchscreen.tap(b.x, b.y);
    await page.waitForTimeout(200);
    check('buttons on the reel can be tapped', (await page.evaluate(() => window.__liked)) === 1);
    await page.context().close();
  }

  console.log('nothing plays where nobody is looking');
  {
    const page = await open(browser, '/', '<article><video id="feed"></video></article><video id="story"></video>');
    const play = (id) => page.evaluate((i) => {
      // Without a source play() never settles, so "still waiting" means the browser was asked.
      const p = document.getElementById(i).play().then(() => 'asked', (e) => e.name);
      return Promise.race([p, new Promise((r) => setTimeout(() => r('asked'), 150))]);
    }, id);
    check('feed videos do not start behind the cover', (await play('feed')) === 'NotAllowedError');
    check('other videos do', (await play('story')) === 'asked');
    await page.evaluate(() => window.__antiscrol.sleep());
    check('in the background nothing starts', (await play('story')) === 'NotAllowedError');
    await page.evaluate(() => window.__antiscrol.wake());
    check('and it works again after coming back', (await play('story')) === 'asked');
    await page.context().close();
  }

  console.log('leaving the home page never shows the feed');
  {
    const home = `<main id="m"><div role="menu" style="height:100px"><canvas width="66" height="66"></canvas></div><div id="feed">${'<article style="height:500px;background:#c33">post</article>'.repeat(4)}</div></main>`;
    const page = await open(browser, '/', home);
    // The site changes the address first and draws the new view 300 ms later.
    const seen = await page.evaluate(() => new Promise((resolve) => {
      let feedFrames = 0, inbox = 0; const t0 = performance.now();
      history.pushState({}, '', '/direct/inbox/');
      setTimeout(() => { document.getElementById('m').innerHTML = '<div id="inbox" style="height:800px;background:#fff">inbox</div>'; }, 300);
      const tick = () => {
        const c = document.getElementById('antiscrol-cover');
        const covered = c && getComputedStyle(c).display !== 'none' && c.getBoundingClientRect().top < 300;
        const a = [...document.querySelectorAll('article')].some((e) => getComputedStyle(e).visibility !== 'hidden');
        if (a && !covered) feedFrames++;
        if (document.getElementById('inbox') && !covered && !inbox) inbox = performance.now() - t0;
        if (performance.now() - t0 < 2500) requestAnimationFrame(tick); else resolve({ feedFrames, inbox });
      };
      tick();
    }));
    check('not a single frame of the feed', seen.feedFrames === 0, seen);
    check('messages appear right after they are drawn', seen.inbox > 0 && seen.inbox < 500, seen);
    await page.context().close();
  }

  console.log('links between stories and messages are handed to the app');
  {
    const page = await open(browser, '/', '<a id="dm" href="/direct/inbox/" style="display:block;height:40px">dm</a><div role="menu" style="height:100px"></div>');
    await page.evaluate(() => document.getElementById('dm').click());
    await page.waitForTimeout(100);
    check('the app switches the tab, the page stays', (await page.evaluate(() => window.__tabs.join())) === '/direct/inbox/' && page.url() === ORIGIN + '/', page.url());
    await page.context().close();
  }

  await browser.close();
  console.log(failures ? `\n${failures} check(s) FAILED.` : '\nAll checks passed.');
  process.exit(failures ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(2); });
