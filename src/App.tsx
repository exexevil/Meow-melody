import { useMemo, useState } from 'react';
import {
  CheckCircle2,
  Clipboard,
  ClipboardCheck,
  Code2,
  Cpu,
  FolderGit2,
  Layers,
  Search,
  ShieldCheck,
  Smartphone,
  Terminal,
} from 'lucide-react';
import {
  BUILD_FACTS,
  filterModules,
  type ModuleCategory,
  PROJECT_MODULES,
  VERIFICATION_NOTES,
} from './data/projectCatalog';

const CATEGORIES: { id: ModuleCategory; label: string }[] = [
  { id: 'all', label: 'All' },
  { id: 'build', label: 'Build & CI' },
  { id: 'navigation', label: 'Pill Nav' },
  { id: 'playback', label: 'Playback & EQ' },
  { id: 'lighting', label: 'Lighting' },
  { id: 'ai', label: 'Meow AI' },
  { id: 'library', label: 'Room & Library' },
  { id: 'ui', label: 'Compose UI' },
  { id: 'tests', label: 'Tests' },
];

const CLI_SNIPPET = `chmod +x gradlew
./gradlew --version
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug`;

export default function App() {
  const [category, setCategory] = useState<ModuleCategory>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [copied, setCopied] = useState(false);

  const visibleModules = useMemo(
    () => filterModules(PROJECT_MODULES, category, searchQuery),
    [category, searchQuery]
  );

  const handleCopyCli = async () => {
    try {
      await navigator.clipboard.writeText(CLI_SNIPPET);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#0D0F14] text-[#F4F5F7] selection:bg-[#E8A47C]/30">
      <div className="mx-auto max-w-6xl px-5 py-10 md:px-10 md:py-14">
        <header className="border-b border-white/10 pb-8">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div className="flex items-center gap-3.5">
              <div className="flex h-12 w-12 items-center justify-center rounded-2xl border border-[#E8A47C]/40 bg-[#1A1E2A] text-[#E8A47C]">
                <Smartphone className="h-6 w-6" aria-hidden="true" />
              </div>
              <div>
                <h1 className="text-2xl font-bold tracking-tight md:text-4xl">
                  Meow Melody <span className="text-[#E8A47C]">♫</span>
                </h1>
                <p className="mt-0.5 text-sm text-[#9BA3B4] md:text-base">
                  Native Android Music Player · Kotlin, Jetpack Compose, Material 3 &amp; Media3
                </p>
              </div>
            </div>
            <div className="inline-flex items-center gap-2 rounded-full border border-[#E8A47C]/30 bg-[#E8A47C]/10 px-4 py-1.5 text-xs font-medium text-[#F7C5A8]">
              <FolderGit2 className="h-3.5 w-3.5" aria-hidden="true" />
              APK Build via GitHub Actions
            </div>
          </div>

          <p className="mt-6 max-w-3xl text-sm leading-relaxed text-[#C2C8D6] md:text-base">
            This repository contains the complete native Android Studio project under{' '}
            <code className="rounded bg-white/8 px-1.5 py-0.5 font-mono text-xs text-[#F7C5A8]">app/</code>{' '}
            with a verified Gradle 8.13 wrapper and automated GitHub Actions workflow at{' '}
            <code className="rounded bg-white/8 px-1.5 py-0.5 font-mono text-xs text-[#F7C5A8]">
              .github/workflows/android-build.yml
            </code>
            . This preview page is a read-only project explorer—it does not substitute a web-based music player for the native APK.
          </p>

          <dl className="mt-7 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {BUILD_FACTS.map((fact) => (
              <div
                key={fact.label}
                className="rounded-xl border border-white/10 bg-[#141822] px-4 py-3.5"
              >
                <dt className="text-[11px] font-medium uppercase tracking-wider text-[#8C95A8]">
                  {fact.label}
                </dt>
                <dd className="mt-1 text-sm font-semibold text-[#F4F5F7]">
                  {fact.value}
                </dd>
              </div>
            ))}
          </dl>
        </header>

        <main className="mt-10 grid gap-8 lg:grid-cols-3">
          <section className="lg:col-span-2" aria-labelledby="modules-heading">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <Layers className="h-5 w-5 text-[#E8A47C]" aria-hidden="true" />
                <h2 id="modules-heading" className="text-lg font-semibold">
                  Native Android Architecture ({visibleModules.length})
                </h2>
              </div>
              <label className="relative flex w-full items-center sm:w-64">
                <span className="sr-only">Search Android modules</span>
                <Search
                  className="pointer-events-none absolute left-3 h-4 w-4 text-[#8C95A8]"
                  aria-hidden="true"
                />
                <input
                  type="search"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Filter modules or paths…"
                  className="w-full rounded-full border border-white/12 bg-[#141822] py-1.5 pl-9 pr-3 text-sm text-[#F4F5F7] placeholder:text-[#7C8598] focus:border-[#E8A47C]/60 focus:outline-none"
                />
              </label>
            </div>

            <nav
              aria-label="Filter modules by subsystem"
              className="mt-4 flex flex-wrap gap-2"
            >
              {CATEGORIES.map((item) => {
                const active = category === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => setCategory(item.id)}
                    aria-pressed={active}
                    className={`rounded-full border px-3.5 py-1.5 text-xs font-medium transition-colors ${
                      active
                        ? 'border-[#E8A47C] bg-[#E8A47C]/20 text-[#F7C5A8]'
                        : 'border-white/10 bg-[#141822] text-[#A8B0C2] hover:border-white/25 hover:text-white'
                    }`}
                  >
                    {item.label}
                  </button>
                );
              })}
            </nav>

            {visibleModules.length === 0 ? (
              <div className="mt-5 rounded-2xl border border-white/10 bg-[#141822] p-8 text-center">
                <p className="text-sm text-[#A8B0C2]">
                  No modules matched &ldquo;{searchQuery}&rdquo;. Try another filter or keyword.
                </p>
              </div>
            ) : (
              <div className="mt-5 grid gap-4 sm:grid-cols-2">
                {visibleModules.map((mod) => (
                  <article
                    key={mod.id}
                    className="flex flex-col rounded-2xl border border-white/10 bg-[#141822] p-5"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <h3 className="text-base font-semibold text-[#F4F5F7]">{mod.name}</h3>
                      <Code2 className="mt-0.5 h-4 w-4 shrink-0 text-[#E8A47C]" aria-hidden="true" />
                    </div>
                    <p className="mt-1 break-all font-mono text-[11px] text-[#7AA2F7]">
                      {mod.path}
                    </p>
                    <p className="mt-2.5 text-sm leading-relaxed text-[#B6BECD]">
                      {mod.summary}
                    </p>
                    <ul className="mt-3 space-y-1.5 text-xs text-[#9BA3B4]">
                      {mod.highlights.map((h) => (
                        <li key={h} className="flex items-start gap-2">
                          <CheckCircle2
                            className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#9ECE6A]"
                            aria-hidden="true"
                          />
                          <span>{h}</span>
                        </li>
                      ))}
                    </ul>
                  </article>
                ))}
              </div>
            )}
          </section>

          <aside className="space-y-6">
            <section className="rounded-2xl border border-white/10 bg-[#141822] p-5">
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Terminal className="h-5 w-5 text-[#E8A47C]" aria-hidden="true" />
                  <h2 className="text-base font-semibold">Build Debug APK</h2>
                </div>
                <button
                  type="button"
                  onClick={handleCopyCli}
                  aria-label="Copy Gradle build commands"
                  className="inline-flex items-center gap-1.5 rounded-lg border border-white/12 bg-white/5 px-2.5 py-1 text-xs font-medium text-[#D6DBE6] hover:bg-white/10"
                >
                  {copied ? (
                    <>
                      <ClipboardCheck className="h-3.5 w-3.5 text-[#9ECE6A]" aria-hidden="true" />
                      Copied
                    </>
                  ) : (
                    <>
                      <Clipboard className="h-3.5 w-3.5" aria-hidden="true" />
                      Copy
                    </>
                  )}
                </button>
              </div>
              <pre className="mt-3 overflow-x-auto rounded-xl border border-white/8 bg-[#0B0D12] p-3.5 font-mono text-xs leading-relaxed text-[#E4E7EE]">
                {CLI_SNIPPET}
              </pre>
              <p className="mt-3 text-xs leading-relaxed text-[#9BA3B4]">
                Or push this repository to GitHub: Actions runs automatically and uploads{' '}
                <code className="inline-block max-w-full overflow-x-auto align-bottom font-mono text-[#F7C5A8]">
                  app/build/outputs/apk/debug/app-debug.apk
                </code>{' '}
                as <strong className="text-[#F4F5F7]">MeowMelody-debug-apk</strong>.
              </p>
            </section>

            <section className="rounded-2xl border border-white/10 bg-[#141822] p-5">
              <div className="flex items-center gap-2">
                <Cpu className="h-5 w-5 text-[#7AA2F7]" aria-hidden="true" />
                <h2 className="text-base font-semibold">Environment &amp; Verification</h2>
              </div>
              <ul className="mt-3 space-y-2.5 text-xs leading-relaxed text-[#B6BECD]">
                {VERIFICATION_NOTES.map((note) => (
                  <li key={note} className="flex items-start gap-2">
                    <ShieldCheck
                      className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#E8A47C]"
                      aria-hidden="true"
                    />
                    <span>{note}</span>
                  </li>
                ))}
              </ul>
            </section>
          </aside>
        </main>
      </div>
    </div>
  );
}
