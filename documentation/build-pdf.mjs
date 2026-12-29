// Builds documentation/FinLedger_Project_Report.pdf from PROJECT_REPORT.md using marked and headless Chrome.
// Usage (from documentation/): npm install --no-save marked@15 && node build-pdf.mjs [path-to-chrome]
import { readFileSync, writeFileSync, unlinkSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { marked } from 'marked';

const here = dirname(fileURLToPath(import.meta.url));
const root = resolve(here, '..');
const md = readFileSync(resolve(root, 'PROJECT_REPORT.md'), 'utf8');
const body = marked.parse(md);
const css = `
@page { size: A4; margin: 22mm 20mm 22mm 25mm; }
body { font-family: "Times New Roman", Times, serif; font-size: 12pt; line-height: 1.5; color: #000; }
h1 { font-size: 22pt; text-align: center; margin-top: 30mm; }
h2 { font-size: 16pt; break-before: page; border-bottom: 1px solid #000; padding-bottom: 2mm; }
h3 { font-size: 13pt; margin-top: 6mm; }
p, li { text-align: justify; }
table { border-collapse: collapse; width: 100%; font-size: 10pt; margin: 3mm 0; break-inside: auto; }
th, td { border: 1px solid #555; padding: 1.5mm 2mm; vertical-align: top; text-align: left; }
th { background: #eee; }
tr { break-inside: avoid; }
code { font-family: "Courier New", monospace; font-size: 9.5pt; }
pre { font-size: 8.5pt; background: #f6f6f6; border: 1px solid #ccc; padding: 3mm; white-space: pre-wrap; break-inside: avoid; }
img { display: block; max-width: 100%; max-height: 225mm; margin: 4mm auto 1mm; break-inside: avoid; }
p:has(> img) + p > em:only-child { display: block; text-align: center; }
.title-page { text-align: center; line-height: 2; }
.title-page p { text-align: center; }
hr { display: none; }
`;
const html = `<!DOCTYPE html><html><head><meta charset="utf-8"><base href="${pathToFileURL(root + '/').href}">
<title>FinLedger Project Report</title><style>${css}</style></head><body>${body}</body></html>`;
const tmp = resolve(root, '.report-print.html');
writeFileSync(tmp, html);
const chrome = process.argv[2] || process.env.CHROME || 'google-chrome';
const out = resolve(here, 'FinLedger_Project_Report.pdf');
try {
  execFileSync(chrome, ['--headless=new', '--disable-gpu', '--no-sandbox', '--allow-file-access-from-files',
    '--no-pdf-header-footer', `--print-to-pdf=${out}`, pathToFileURL(tmp).href], { stdio: 'inherit' });
  console.log('Wrote ' + out);
} finally {
  unlinkSync(tmp);
}
