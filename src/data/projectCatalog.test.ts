import test from 'node:test';
import assert from 'node:assert/strict';
import { filterModules, PROJECT_MODULES } from './projectCatalog';

test('filterModules returns all items for all category and empty search', () => {
  const all = filterModules(PROJECT_MODULES, 'all', '');
  assert.equal(all.length, PROJECT_MODULES.length);
});

test('filterModules narrows by category', () => {
  const nav = filterModules(PROJECT_MODULES, 'navigation', '');
  assert.equal(nav.length, 2);
  assert.ok(nav.every((item) => item.category === 'navigation'));
});

test('filterModules searches path, summary, and highlights case-insensitively', () => {
  const result = filterModules(PROJECT_MODULES, 'all', 'TeeAudioProcessor');
  assert.ok(result.some((item) => item.id === 'playback'));
  const fb = filterModules(PROJECT_MODULES, 'ui', 'Floating Music Button');
  assert.ok(fb.some((item) => item.id === 'floating-button'));
  const sync = filterModules(PROJECT_MODULES, 'tests', '1,800-track');
  assert.ok(sync.some((item) => item.id === 'unit-tests'));
  const none = filterModules(PROJECT_MODULES, 'build', 'nonexistent-keyword-xyz');
  assert.equal(none.length, 0);
});
