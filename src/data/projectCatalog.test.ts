import test from 'node:test';
import assert from 'node:assert/strict';
import { filterModules, PROJECT_MODULES } from './projectCatalog';

test('filterModules returns all items for all category and empty search', () => {
  const all = filterModules(PROJECT_MODULES, 'all', '');
  assert.equal(all.length, PROJECT_MODULES.length);
});

test('filterModules narrows by category including ai and lighting', () => {
  const nav = filterModules(PROJECT_MODULES, 'navigation', '');
  assert.equal(nav.length, 2);
  assert.ok(nav.every((item) => item.category === 'navigation'));

  const ai = filterModules(PROJECT_MODULES, 'ai', '');
  assert.equal(ai.length, 1);
  assert.equal(ai[0]?.id, 'meow-ai');

  const lighting = filterModules(PROJECT_MODULES, 'lighting', '');
  assert.equal(lighting.length, 1);
  assert.equal(lighting[0]?.id, 'animated-lighting');
});

test('filterModules searches path, summary, and highlights case-insensitively', () => {
  const result = filterModules(PROJECT_MODULES, 'all', 'TeeAudioProcessor');
  assert.ok(result.some((item) => item.id === 'playback'));
  const fb = filterModules(PROJECT_MODULES, 'ui', 'Floating Music Button');
  assert.ok(fb.some((item) => item.id === 'floating-button'));
  const room = filterModules(PROJECT_MODULES, 'tests', 'RoomMigrationValidationTest');
  assert.ok(room.some((item) => item.id === 'unit-tests'));
  const none = filterModules(PROJECT_MODULES, 'build', 'nonexistent-keyword-xyz');
  assert.equal(none.length, 0);
});
