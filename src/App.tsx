import { useMemo, useState } from 'react';
import {
  ArrowDown, ArrowRight, AudioLines, AudioWaveform, BadgeCheck, Battery,
  BookOpen, Check, ChevronDown, CircleDot, Code2, Command, Cpu, Download,
  ExternalLink, FileAudio, Github, Headphones, Heart, Layers3, Library,
  ListMusic, LockKeyhole, Menu, Mic2, Music2, Play, Radio, Search,
  ShieldCheck, Sparkles, Volume2, WandSparkles, Waves, X, Zap,
} from 'lucide-react';

const REPO = 'https://github.com/exexevil/Meow-melody';
const ACTIONS = REPO + '/actions';
const CI = REPO + '/actions/workflows/android-build.yml';
const RELEASES = REPO + '/releases';
const LATEST = REPO + '/releases/latest';
const LICENSE_NOTE = 'No LICENSE file is currently present in this repository.';

const features = [
  { icon: Library, title: 'A library that stays yours', text: 'Scan audio already stored on your device, browse a structured local collection, and keep playlists, favourites, history and queue data on-device.' },
  { icon: AudioWaveform, title: 'Playback built for Android', text: 'Media3-powered playback with a media session, background playback, gapless support, sleep timer and configurable crossfade behaviour.' },
  { icon: Waves, title: 'Audio tools & visual feedback', text: 'A playback visualizer, supported audio effects, balance and mono controls, plus analysis-driven bass enhancement components.' },
  { icon: Sparkles, title: 'Meow AI — without cloud calls', text: 'Local DJ ranking, natural-language library search, mood mixes and library analysis use information already available in your music library.' },
  { icon: CaptionsIcon, title: 'Lyrics when you want them', text: 'Optional online lyrics lookup, local lyrics cache, manual lyrics and saved lyric content. Normal local playback does not depend on lyrics.' },
  { icon: WandSparkles, title: 'Make the interface yours', text: 'Appearance controls, accent colours, player styles, navigation editing, floating controls and a broad set of settings.' },
];

function CaptionsIcon(props: React.ComponentProps<typeof Music2>) {
  return <BookOpen {...props} />;
}

const capabilities = [
  ['Local music library', 'MediaStore-based discovery with Room-backed library data'],
  ['Playback service', 'AndroidX Media3 MediaLibraryService and media session'],
  ['Playlists & queue', 'Persistent playlists, favourites, saved queues and history'],
  ['Audio experience', 'Visualizer signal processing, audio effects and bass analysis'],
  ['On-device intelligence', 'AI DJ, smart local search, mood mixes and library assistant'],
  ['Personalisation', 'Theme, accent, player appearance and editable navigation'],
  ['Home-screen widgets', 'Five widget presentations: Minimal, Compact, Standard, Artwork and Glass'],
  ['Car integration', 'Media-library service integration for compatible Android Auto hosts'],
  ['Backup & restore', 'In-app JSON backup and appearance preset import/export'],
];

const stack = [
  ['Kotlin 2.2.20', 'Android application language'],
  ['Jetpack Compose', 'Declarative native interface'],
  ['Material 3', 'Components and theming'],
  ['AndroidX Media3 1.11.1', 'Playback and media sessions'],
  ['Room 2.8.5', 'Structured local persistence'],
  ['DataStore 1.2.1', 'Preferences and appearance state'],
  ['Coroutines 1.10.2', 'Asynchronous application work'],
  ['WorkManager 2.12.0', 'Deferred background analysis'],
  ['Coil 2.7.0', 'Artwork image loading'],
];

const architecture = [
  { name: 'Compose UI', desc: 'Screens, player, navigation and settings', icon: Layers3 },
  { name: 'App state & domain', desc: 'Library, playback and customisation logic', icon: Code2 },
  { name: 'Local data', desc: 'Room database and DataStore preferences', icon: Library },
  { name: 'Android media', desc: 'MediaStore, Media3 service and audio output', icon: Radio },
];

const faqs = [
  ['Does Meow Melody stream music?', 'No. Meow Melody is a local Android music player. It plays audio available on your device; it is not a hosted music catalogue or streaming service.'],
  ['Does Meow AI send my library to a cloud AI?', 'The current Android source describes the AI DJ, smart search, mood mixes and Library Assistant as local deterministic/on-device logic. It does not make cloud AI calls.'],
  ['Does the app need internet?', 'Normal local library and playback functions are designed to work locally. Internet access is used for the optional online lyrics lookup through the configured API and LRCLIB.'],
  ['Can I download an APK?', 'You can inspect GitHub Actions for CI artifacts and GitHub Releases for published release packages. A successful workflow artifact and a published release are different things.'],
  ['Is Meow Melody open source?', LICENSE_NOTE + ' The source is publicly viewable, but you should not assume reuse, redistribution or modification rights until the owner adds a license.'],
];

function App() {
  const [menuOpen, setMenuOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [openFaq, setOpenFaq] = useState<number | null>(0);
  const [copied, setCopied] = useState(false);
  const visibleCapabilities = useMemo(() => capabilities.filter(([name, desc]) => (name + ' ' + desc).toLowerCase().includes(query.toLowerCase())), [query]);
  const copyCommand = async () => {
    try {
      await navigator.clipboard.writeText('./gradlew :app:assembleDebug');
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1600);
    } catch { setCopied(false); }
  };

  const closeMenu = () => setMenuOpen(false);
  const navLinks = [['Features', '#features'], ['Experience', '#experience'], ['Technology', '#technology'], ['Privacy', '#privacy'], ['FAQ', '#faq']];

  return (
    <div className="site-shell">
      <div className="announcement"><span className="announcement-dot" /> A local-first Android music experience <a href={REPO}>Explore the source <ArrowRight size={13} /></a></div>
      <header className="site-header">
        <a className="brand" href="#top" aria-label="Meow Melody home">
          <span className="brand-mark"><AudioWaveform size={22} /></span>
          <span><strong>meow melody</strong><small>LISTEN YOUR WAY</small></span>
        </a>
        <nav className={menuOpen ? 'nav-links nav-open' : 'nav-links'} aria-label="Main navigation">
          {navLinks.map(([label, href]) => <a key={href} href={href} onClick={closeMenu}>{label}</a>)}
          <a className="nav-mobile-cta" href={REPO} onClick={closeMenu}>View GitHub <ArrowUpRightIcon /></a>
        </nav>
        <div className="header-actions">
          <a className="button button-quiet header-github" href={REPO}><Github size={16} /> GitHub <ExternalLink size={13} /></a>
          <a className="button button-primary header-download" href={LATEST}><Download size={16} /> Get the app</a>
          <button className="menu-toggle" onClick={() => setMenuOpen(!menuOpen)} aria-label={menuOpen ? 'Close menu' : 'Open menu'}>{menuOpen ? <X /> : <Menu />}</button>
        </div>
      </header>

      <main id="top">
        <section className="hero section-wrap">
          <div className="hero-copy">
            <div className="eyebrow"><span className="eyebrow-line" /> YOUR MUSIC. YOUR SPACE.</div>
            <h1>Every track.<br /><span>Closer to you.</span></h1>
            <p className="hero-lede">A thoughtful Android music player for the collection you already own. Rich playback, meaningful personalisation and helpful on-device intelligence — without turning your listening into a cloud service.</p>
            <div className="hero-actions">
              <a className="button button-primary button-large" href={LATEST}><Download size={17} /> Explore downloads <ArrowRight size={16} /></a>
              <a className="button button-outline button-large" href={REPO}><Github size={17} /> View source</a>
            </div>
            <div className="hero-proof"><span><Check size={14} /> Local-first listening</span><span><Check size={14} /> On-device AI tools</span><span><Check size={14} /> Android native</span></div>
          </div>
          <div className="hero-art" aria-label="Abstract music player artwork">
            <div className="art-glow" />
            <div className="player-card">
              <div className="player-top"><span className="tiny-label"><span className="live-dot" /> NOW PLAYING</span><span className="player-more">•••</span></div>
              <div className="album-art">
                <div className="album-orbit orbit-one" /><div className="album-orbit orbit-two" />
                <div className="album-sun" /><div className="album-horizon" /><div className="album-moon" />
                <span className="album-word">MELODY</span>
              </div>
              <div className="track-info"><div><strong>Golden Hour</strong><span>Ambient collection · Local library</span></div><Heart size={18} /></div>
              <div className="track-progress"><span /><i /></div>
              <div className="track-times"><span>1:42</span><span>3:58</span></div>
              <div className="player-controls"><span><ListMusic /></span><span><ArrowDown className="rotate-icon" /></span><span className="play-button"><Play fill="currentColor" size={19} /></span><span><ArrowRight /></span><span><Volume2 /></span></div>
              <div className="visualizer">{Array.from({length: 34}, (_, i) => <i key={i} style={{height: (12 + ((i * 17 + 9) % 33)) + 'px'}} />)}</div>
            </div>
            <div className="float-chip chip-ai"><Sparkles size={15} /><span><b>Meow AI</b><small>Local intelligence</small></span><span className="chip-check"><Check size={12} /></span></div>
            <div className="float-chip chip-library"><Library size={16} /><span><b>Your library</b><small>Stored on device</small></span></div>
            <div className="hero-caption">A native listening experience, designed around your own collection.</div>
          </div>
          <a className="scroll-cue" href="#features"><span>DISCOVER MEOW MELODY</span><ArrowDown size={14} /></a>
        </section>

        <section className="trust-strip"><div><strong>LOCAL-FIRST</strong><span>Music stays on your device</span></div><div><strong>MEDIA3 ENGINE</strong><span>Native Android playback</span></div><div><strong>ON-DEVICE AI</strong><span>No cloud AI calls in current app flow</span></div><div><strong>PERSONAL BY DESIGN</strong><span>Customise the listening space</span></div></section>

        <section className="section section-wrap" id="features">
          <div className="section-heading"><div><div className="eyebrow"><span className="eyebrow-line" /> THE CORE EXPERIENCE</div><h2>More than a play button.</h2></div><p>Everything is shaped around one simple idea: your music collection should feel organised, responsive and personal.</p></div>
          <div className="feature-grid">{features.map(({icon: Icon, title, text}, i) => <article className="feature-card" key={title}><div className="feature-icon"><Icon size={21} /></div><span className="feature-index">0{i + 1}</span><h3>{title}</h3><p>{text}</p><div className="feature-rule" /></article>)}</div>
        </section>

        <section className="experience-section" id="experience">
          <div className="section-wrap experience-inner">
            <div className="section-heading"><div><div className="eyebrow"><span className="eyebrow-line" /> MADE FOR YOUR LISTENING HABITS</div><h2>A familiar library.<br /><span>A more personal player.</span></h2></div><p>Meow Melody combines a local music collection with flexible playback, useful discovery tools and a configurable interface.</p></div>
            <div className="experience-layout">
              <div className="experience-visual">
                <div className="visual-window">
                  <div className="visual-window-head"><span /><span /><span /><small>MEOW MELODY / PLAYER</small></div>
                  <div className="visual-window-body">
                    <div className="visual-art"><div className="visual-art-circle" /><div className="visual-art-wave" /></div>
                    <div className="visual-track"><b>Your next favourite moment.</b><small>Music from your device</small></div>
                    <div className="visual-bars">{Array.from({length: 44}, (_, i) => <i key={i} style={{height: (8 + ((i * 13 + 5) % 38)) + 'px'}} />)}</div>
                    <div className="visual-bottom"><span>‹‹</span><b><Play size={14} fill="currentColor" /></b><span>››</span></div>
                  </div>
                </div>
                <div className="visual-note"><AudioLines size={17} /><span>Visual feedback follows playback — not microphone input.</span></div>
              </div>
              <div className="experience-list">
                <article><span>01</span><div><h3>Keep your library close</h3><p>Discover audio through Android MediaStore. Your playlists, favourites, queue snapshots, lyrics cache and preferences are persisted locally.</p></div></article>
                <article><span>02</span><div><h3>Shape the sound</h3><p>Explore available audio controls, signal visualisation, balance and mono options, plus analysis-driven enhancement features. Actual effect support varies by device and output.</p></div></article>
                <article><span>03</span><div><h3>Let your library guide discovery</h3><p>Meow AI can rank tracks, interpret natural-language searches and prepare mood-based mixes using local metadata and listening context.</p></div></article>
                <article><span>04</span><div><h3>Make the interface feel like yours</h3><p>Adjust themes, accent colours, player appearance and navigation destinations. Your appearance choices are saved for the next session.</p></div></article>
              </div>
            </div>
          </div>
        </section>

        <section className="section section-wrap" id="capabilities">
          <div className="section-heading"><div><div className="eyebrow"><span className="eyebrow-line" /> CAPABILITY DIRECTORY</div><h2>Explore what’s inside.</h2></div><p>Search the feature map to find the parts of Meow Melody that matter to you.</p></div>
          <div className="capability-panel">
            <label className="search-box"><Search size={17} /><input value={query} onChange={e => setQuery(e.target.value)} placeholder="Search playback, widgets, backup, AI…" /><span>{visibleCapabilities.length} / {capabilities.length}</span></label>
            <div className="capability-list">{visibleCapabilities.map(([name, desc], i) => <div className="capability-row" key={name}><span className="capability-number">{String(i + 1).padStart(2, '0')}</span><strong>{name}</strong><span>{desc}</span><Check size={16} /></div>)}{visibleCapabilities.length === 0 && <p className="empty-state">No matching capability. Try another keyword.</p>}</div>
          </div>
        </section>

        <section className="ai-section" id="ai">
          <div className="section-wrap ai-layout">
            <div className="ai-copy"><div className="eyebrow"><span className="eyebrow-line" /> INTELLIGENCE, KEPT LOCAL</div><h2>Smart music tools.<br /><span>No cloud AI dependency.</span></h2><p>Meow AI is a set of local music-library tools — not a cloud chatbot. It works with the metadata and listening information available inside the app.</p><div className="ai-points"><div><Sparkles /><span><b>AI DJ</b><small>Ranks and spaces tracks for a more varied queue.</small></span></div><div><Search /><span><b>Smart Search</b><small>Understands practical filters and natural-language queries.</small></span></div><div><Waves /><span><b>Mood Mixes</b><small>Builds mixes from local tags, genres, notes and history.</small></span></div><div><ShieldCheck /><span><b>Library Assistant</b><small>Analyses local metadata and can present reviewable changes.</small></span></div></div></div>
            <div className="ai-visual"><div className="ai-orbit orbit-a" /><div className="ai-orbit orbit-b" /><div className="ai-core"><CatIcon /><span>MEOW<br />AI</span></div><div className="ai-tag tag-one"><Sparkles size={14} /> Local DJ</div><div className="ai-tag tag-two"><Search size={14} /> Smart search</div><div className="ai-tag tag-three"><Heart size={14} /> Mood mixes</div><div className="ai-tag tag-four"><Library size={14} /> Library insight</div></div>
          </div>
        </section>

        <section className="section section-wrap" id="technology">
          <div className="section-heading"><div><div className="eyebrow"><span className="eyebrow-line" /> UNDER THE HOOD</div><h2>Native Android, end to end.</h2></div><p>The Android application is built as a native Kotlin project. The browser-based repository explorer and lyrics API are separate supporting components.</p></div>
          <div className="architecture-grid">{architecture.map(({name, desc, icon: Icon}, i) => <div className="architecture-card" key={name}><span className="architecture-step">0{i + 1}</span><Icon size={22} /><h3>{name}</h3><p>{desc}</p></div>)}</div>
          <div className="stack-panel"><div className="stack-title"><Cpu size={18} /><div><b>Technology stack</b><small>Versions documented in the repository</small></div></div><div className="stack-grid">{stack.map(([name, desc]) => <div key={name}><strong>{name}</strong><span>{desc}</span></div>)}</div></div>
          <div className="tech-footnote">Build baseline documented in the project: JDK 17 · Android SDK Platform 36 · Gradle 8.13 · Android Gradle Plugin 8.13.2.</div>
        </section>

        <section className="privacy-section" id="privacy">
          <div className="section-wrap privacy-layout">
            <div><div className="eyebrow"><span className="eyebrow-line" /> PRIVACY & NETWORK TRANSPARENCY</div><h2>Your collection<br /><span>is not a cloud upload.</span></h2><p>Meow Melody is designed around local playback and local persistence. The optional online lyrics feature is the main user-facing network path documented in the current Android source.</p><a className="text-link" href={REPO + '/blob/main/README.md'}>Read the technical privacy notes <ArrowRight size={15} /></a></div>
            <div className="privacy-table"><div><span><Library size={17} /> Music library scan</span><b className="local-status">LOCAL</b><small>Android MediaStore</small></div><div><span><ListMusic size={17} /> Playlists & preferences</span><b className="local-status">LOCAL</b><small>Room database and DataStore</small></div><div><span><Sparkles size={17} /> Meow AI tools</span><b className="local-status">ON-DEVICE</b><small>Local logic; no cloud AI calls</small></div><div><span><FileAudio size={17} /> Online lyrics lookup</span><b className="network-status">OPTIONAL NETWORK</b><small>Requested title sent to configured lyrics service</small></div><div><span><Mic2 size={17} /> Microphone recording</span><b className="local-status">NOT REQUESTED</b><small>Visualizer uses playback signal, not mic capture</small></div></div>
          </div>
        </section>

        <section className="section section-wrap" id="build">
          <div className="section-heading"><div><div className="eyebrow"><span className="eyebrow-line" /> DOWNLOAD & DEVELOPMENT</div><h2>Choose your next step.</h2></div><p>Use GitHub for source inspection, automated builds, and published releases. Check the run status before relying on an artifact.</p></div>
          <div className="download-grid">
            <article className="download-card download-primary"><div className="download-icon"><Download /></div><span className="download-label">FOR LISTENERS</span><h3>Get Meow Melody</h3><p>Open the GitHub Releases page to find packages that have been published by the project owner.</p><a className="button button-primary" href={LATEST}>View latest release <ArrowRight size={16} /></a><small>Release availability depends on published tags and assets.</small></article>
            <article className="download-card"><div className="download-icon"><Zap /></div><span className="download-label">FOR TESTERS</span><h3>Try a CI build</h3><p>Debug APK artifacts are uploaded by successful Android CI workflow runs. Sign in to GitHub if required to download an artifact.</p><a className="button button-outline" href={CI}>Open Android CI <ExternalLink size={15} /></a><small>CI artifacts are temporary and are not the same as Releases.</small></article>
            <article className="download-card"><div className="download-icon"><Code2 /></div><span className="download-label">FOR DEVELOPERS</span><h3>Explore the source</h3><p>Review the Kotlin application, supporting lyrics API, web explorer, tests and build workflows.</p><a className="button button-outline" href={REPO}>Browse repository <Github size={15} /></a><small>Public source visibility does not grant a reuse license.</small></article>
          </div>
          <div className="build-command"><div><TerminalIcon /><span><b>Build a debug APK locally</b><small>Requires JDK 17 and Android SDK Platform 36.</small></span></div><code>./gradlew :app:assembleDebug</code><button onClick={copyCommand} aria-label="Copy build command">{copied ? <Check size={16} /> : <Command size={16} />}{copied ? 'Copied' : 'Copy'}</button></div>
        </section>

        <section className="faq-section" id="faq"><div className="section-wrap faq-layout"><div><div className="eyebrow"><span className="eyebrow-line" /> GOOD TO KNOW</div><h2>Questions,<br /><span>answered clearly.</span></h2><p>Important details about what the app does — and what it does not claim to do.</p></div><div className="faq-list">{faqs.map(([q, a], i) => <article className={openFaq === i ? 'faq-item faq-open' : 'faq-item'} key={q}><button onClick={() => setOpenFaq(openFaq === i ? null : i)} aria-expanded={openFaq === i}><span>{q}</span><ChevronDown size={18} /></button>{openFaq === i && <p>{a}</p>}</article>)}</div></div></section>

        <section className="closing-cta"><div className="section-wrap closing-inner"><div className="closing-icon"><Headphones size={25} /></div><div><div className="eyebrow">YOUR MUSIC, YOUR WAY</div><h2>Make room for the music.</h2><p>Explore Meow Melody, inspect the implementation and follow development on GitHub.</p></div><a className="button button-light" href={REPO}>Explore Meow Melody <ArrowRight size={16} /></a></div></section>
      </main>

      <footer className="site-footer"><div className="section-wrap footer-main"><a className="brand footer-brand" href="#top"><span className="brand-mark"><AudioWaveform size={22} /></span><span><strong>meow melody</strong><small>LISTEN YOUR WAY</small></span></a><p>A local-first Android music player.<br />Built for personal listening and control.</p><div className="footer-links"><a href={REPO}>GitHub <ExternalLink size={13} /></a><a href={ACTIONS}>Builds <ExternalLink size={13} /></a><a href={RELEASES}>Releases <ExternalLink size={13} /></a><a href={REPO + '/blob/main/README.md'}>Documentation <ExternalLink size={13} /></a></div></div><div className="section-wrap footer-bottom"><span>© {new Date().getFullYear()} Meow Melody · Independent Android project</span><span>Made for the music you already own.</span></div></footer>
    </div>
  );
}

function ArrowUpRightIcon() { return <ExternalLink size={14} />; }
function CatIcon() { return <span className="cat-symbol">m</span>; }
function TerminalIcon() { return <TerminalIconInner />; }
function TerminalIconInner() { return <Code2 size={19} />; }

export default App;
