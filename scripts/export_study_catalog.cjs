#!/usr/bin/env node
// Rebuild the database seed from the existing X-P grammar and FE Kanji catalogs.
const fs = require('node:fs');
const path = require('node:path');
const workspace = path.resolve(__dirname, '../..');
const xp = path.join(workspace, 'miraigo-x-p');
const ts = require(path.join(xp, 'node_modules/typescript'));
const modules = new Map();
function load(file) {
  if (modules.has(file)) return modules.get(file).exports;
  const module = { exports: {} };
  modules.set(file, module);
  const code = ts.transpileModule(fs.readFileSync(file, 'utf8'), {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  }).outputText;
  new Function('require', 'module', 'exports', code)((name) => {
    if (!name.startsWith('@/')) throw new Error('Unsupported import ' + name);
    return load(path.join(xp, 'src', name.slice(2)) + '.ts');
  }, module, module.exports);
  return module.exports;
}
const grammar = load(path.join(xp, 'src/features/grammar/data/catalog.ts'));
const words = new Map();
const directory = path.join(workspace, 'miraigo-fe/data/kanji');
for (const file of fs.readdirSync(directory).filter(name => name.endsWith('.json')).sort()) {
  const data = JSON.parse(fs.readFileSync(path.join(directory, file), 'utf8')).kanjialiveData;
  for (const example of data?.examples ?? []) {
    const match = /^\s*(.+?)（([^（）]+)）\s*$/u.exec(example.japanese ?? '');
    const meaning = example.meaning?.vietnamese || example.meaning?.vi;
    if (!match || typeof meaning !== 'string' || !/[À-ỹđĐ]/u.test(meaning) || match[1].length > 100 || match[2].length > 200) continue;
    if (!/^[ぁ-ゖァ-ヺー・\s、,]+$/u.test(match[2])) continue;
    const key = match[1] + '\0' + match[2];
    if (!words.has(key)) words.set(key, { term: match[1], reading: match[2], meaning });
  }
}
const catalog = { levels: grammar.grammarLevels, points: grammar.grammarPoints, referenceWords: [...words.values()].slice(0, 1500) };
const output = path.resolve(__dirname, '../src/main/resources/study/catalog.json');
fs.mkdirSync(path.dirname(output), { recursive: true });
fs.writeFileSync(output, JSON.stringify(catalog, null, 2) + '\n');
console.log(JSON.stringify({ grammar: catalog.points.length, vocabulary: catalog.referenceWords.length, output }));
