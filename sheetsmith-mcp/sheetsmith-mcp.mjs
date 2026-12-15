#!/usr/bin/env node
// SheetSmith as tools for an MCP client, over stdio. No dependencies; Node 20+.
//
//   SHEETSMITH_URL      address of the backend, default http://localhost:8090
//   SHEETSMITH_API_KEY  a key from Settings > API keys
import { readFile, writeFile, stat } from 'node:fs/promises';
import { basename, dirname, extname, join, resolve } from 'node:path';
import { createInterface } from 'node:readline';

const BASE = (process.env.SHEETSMITH_URL || 'http://localhost:8090').replace(/\/+$/, '');
const KEY = process.env.SHEETSMITH_API_KEY || '';
const sessions = new Map(); // path + size + mtime -> session id, so a file is uploaded once

async function call(path, init = {}) {
  if (!KEY) throw new Error('SHEETSMITH_API_KEY is not set.');
  let response;
  try {
    response = await fetch(BASE + '/api' + path, {
      ...init,
      headers: { Authorization: `Bearer ${KEY}`, ...init.headers },
    });
  } catch {
    throw new Error(`SheetSmith does not answer at ${BASE}. Is it running?`);
  }
  if (response.ok) return response;
  if (response.status === 401) throw new Error('SheetSmith refused the API key.');
  const body = await response.text();
  let message = body;
  try { message = JSON.parse(body).message || body; } catch { /* not JSON */ }
  throw new Error(message || `SheetSmith answered ${response.status}.`);
}

const post = (path, value) => call(path, {
  method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(value),
});

async function form(path) {
  const data = new FormData();
  data.append('file', new Blob([await readFile(path)]), basename(path));
  return data;
}

async function open(path) {
  const file = resolve(path);
  const info = await stat(file);
  const id = `${file}|${info.size}|${info.mtimeMs}`;
  if (!sessions.has(id)) {
    const session = await (await call('/chat/sessions', { method: 'POST', body: await form(file) })).json();
    sessions.set(id, session.sessionId);
  }
  return sessions.get(id);
}

// An existing file is never replaced, the input least of all.
async function save(bytes, wanted) {
  const ext = extname(wanted);
  const stem = wanted.slice(0, wanted.length - ext.length);
  for (let n = 1; ; n++) {
    const path = n === 1 ? wanted : `${stem}-${n}${ext}`;
    try {
      await writeFile(path, bytes, { flag: 'wx' });
      return path;
    } catch (e) {
      if (e.code !== 'EEXIST') throw e;
    }
  }
}

const query = async (path, tool, args) =>
  (await post(`/chat/sessions/${await open(path)}/query`, { tool, args })).json();

const str = (description) => ({ type: 'string', description });
const path = str('Path of the .xlsx file on this machine');

const tools = {
  describe_workbook: {
    description: 'Sheets, columns and their types in an Excel file. Call before query_workbook.',
    input: { path },
    run: (a) => query(a.path, 'GET_SCHEMA', {}),
  },
  query_workbook: {
    description: 'Run one read-only DuckDB SELECT over an Excel file; sheets are tables. Columns holding personal data are withheld by SheetSmith.',
    input: { path, sql: str('One SELECT or WITH ... SELECT, no semicolon') },
    run: (a) => query(a.path, 'RUN_SQL', { sql: a.sql }),
  },
  check_workbook: {
    description: 'Find what looks wrong in an Excel file: numbers stored as text, duplicates, broken or inconsistent formulas. Returns places and kinds of problem.',
    input: { path },
    run: async (a) => {
      const id = await open(a.path);
      const [health, formulas] = await Promise.all([
        call(`/chat/sessions/${id}/health`).then((r) => r.json()),
        call(`/chat/sessions/${id}/formulas`).then((r) => r.json()),
      ]);
      return {
        data: health.map(({ sheet, column, problem, count }) => ({ sheet, column, problem, count })),
        formulas: formulas.findings.map(({ sheet, range, problem }) => ({ sheet, range, problem })),
      };
    },
  },
  list_recipes: {
    description: 'Saved SheetSmith recipes: checked sequences of edits that can be replayed on a file.',
    input: {},
    run: async () => (await call('/recipes')).json(),
  },
  apply_recipe: {
    description: 'Replay a saved recipe on an Excel file and write the result next to it as a new file. The input is not changed. No model is called.',
    input: { path, recipe_id: { type: 'integer', description: 'id from list_recipes' },
      output: str('Where to write the result; default <name>-done.xlsx. An existing file is not replaced.') },
    optional: ['output'],
    run: async (a) => {
      const file = resolve(a.path);
      const response = await call(`/recipes/${a.recipe_id}/run`, { method: 'POST', body: await form(file) });
      const target = a.output ? resolve(a.output) : join(dirname(file), basename(file, extname(file)) + '-done.xlsx');
      const written = await save(Buffer.from(await response.arrayBuffer()), target);
      return { written, status: response.headers.get('x-sheetsmith-status'),
        failed_steps: Number(response.headers.get('x-sheetsmith-failed') || 0) };
    },
  },
  compare_workbooks: {
    description: 'Reconcile two Excel files (e.g. invoices against a bank statement). SheetSmith picks the matching columns. Returns counts; the differing rows go into a report file and are not returned.',
    input: { left: path, right: path,
      output: str('Where to write the report; default comparison.xlsx next to the first file. An existing file is not replaced.') },
    optional: ['output'],
    run: async (a) => {
      const [left, right] = [await open(a.left), await open(a.right)];
      const found = await (await call(`/reconcile/suggest?${new URLSearchParams({ left, right })}`)).json();
      if (!found.left || !found.right) throw new Error('No columns in the two files seem to match each other.');
      const request = { left: { sessionId: left, ...found.left }, right: { sessionId: right, ...found.right }, ignoreSign: false };
      const result = await (await post('/reconcile', request)).json();
      const report = await post('/reconcile/report', request);
      const target = a.output ? resolve(a.output) : join(dirname(resolve(a.left)), 'comparison.xlsx');
      return { matched_by: { left: found.left, right: found.right }, counts: result.counts,
        report: await save(Buffer.from(await report.arrayBuffer()), target) };
    },
  },
};

const send = (message) => process.stdout.write(JSON.stringify({ jsonrpc: '2.0', ...message }) + '\n');

async function handle({ id, method, params }) {
  if (id === undefined) return; // notifications need no answer
  switch (method) {
    case 'initialize':
      return send({ id, result: { protocolVersion: params?.protocolVersion || '2025-06-18',
        capabilities: { tools: {} }, serverInfo: { name: 'sheetsmith', version: '0.1.0' } } });
    case 'ping':
      return send({ id, result: {} });
    case 'tools/list':
      return send({ id, result: { tools: Object.entries(tools).map(([name, t]) => ({
        name, description: t.description,
        inputSchema: { type: 'object', properties: t.input,
          required: Object.keys(t.input).filter((k) => !t.optional?.includes(k)) },
      })) } });
    case 'tools/call': {
      const tool = tools[params?.name];
      if (!tool) return send({ id, error: { code: -32602, message: `Unknown tool: ${params?.name}` } });
      try {
        const out = await tool.run(params.arguments || {});
        return send({ id, result: { content: [{ type: 'text', text: JSON.stringify(out, null, 1) }] } });
      } catch (e) {
        return send({ id, result: { isError: true, content: [{ type: 'text', text: e.message }] } });
      }
    }
    default:
      return send({ id, error: { code: -32601, message: `Unknown method: ${method}` } });
  }
}

createInterface({ input: process.stdin }).on('line', (line) => {
  if (!line.trim()) return;
  let message;
  try { message = JSON.parse(line); } catch {
    return send({ id: null, error: { code: -32700, message: 'Parse error' } });
  }
  handle(message);
});
