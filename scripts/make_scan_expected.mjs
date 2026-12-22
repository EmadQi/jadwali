// يطلّع نتيجة قراءة العلبة (www/js/scan/parse.js) لأمثلة كثيرة، عشان ScanTest في التطبيق الجديد يتأكد إنها مطابقة.
// التشغيل: node scripts/make_scan_expected.mjs. ينحذف مع www يوم التبديل.
import { readFile, writeFile } from 'node:fs/promises';
const src = await readFile(new URL('../www/js/scan/parse.js', import.meta.url), 'utf8');
const m = await import('data:text/javascript;base64,' + Buffer.from(src).toString('base64'));
const G = '\x1d';
const gtin = (d13) => { const d = [...d13].map(Number); return d13 + (10 - d.reduce((s, n, i) => s + n * (i % 2 ? 1 : 3), 0) % 10) % 10; };
const g = gtin('0628507400012');
const codes = [
  `01${g}1727033110AB12${G}21SER99`, `${G}01${g}1727020010LOT-7`, `]d201${g}2112345${G}1728123110X1`, `(01)${g}(17)270331(10)AB12(21)77`,
  `(01)${g}(17)271300`, `01${g}`, `010628507400012017270331`, `17270331`, `${g.slice(1)}`, '6281234567890', '5000158065772', 'https://example.com/x', '', '  ',
  `01${g}172703`, `01${g}${G}240ZZ${G}7112233${G}17290600`, `10AB${G}17270331`, `21123${G}01${g}`, `99xx`, '12345678', '96385074', `01${g}1727033110A B${G}`,
];
const B = (...l) => l.map(([text, height]) => ({ text, height }));
const texts = [
  B(['Panadol', 80], ['Extra', 40], ['Paracetamol 500 mg / Caffeine 65mg', 25], ['24 Tablets', 20], ['EXP 03/2027', 15], ['LOT: AB1234', 15]),
  B(['GLUCOPHAGE®', 90], ['metformin hydrochloride', 30], ['1000 mg film-coated tablets', 28], ['Keep out of reach of children', 10], ['EXP: MAR 2028 B.No 7781Z', 12]),
  B(['AUGMENTIN 1g', 70], ['amoxicillin/clavulanate', 30], ['Batch No. X-99-1\nExp. Date 31.03.27', 14]),
  B(['Ventolin', 60], ['Salbutamol Inhaler 100 mcg/dose', 30], ['200 puffs', 20], ['Use before 2027-11', 10]),
  B(['بنادول إكسترا', 60], ['٥٠٠ ملغ ٢٤ قرص', 30], ['تاريخ الانتهاء: ٠٣/٢٠٢٧', 12], ['رقم التشغيلة: KL889', 12]),
  B(['Adol Syrup', 50], ['120 mg/5 ml', 30], ['oral suspension 100ml', 20], ['best before 12-28', 10]),
  B(['Insulin Lantus', 50], ['100 units/ml', 30], ['pre-filled pen', 20], ['expiry 2027/6', 10]),
  B(['Vitamin D3 50,000 IU', 50], ['Capsules', 20], ['www.example.com', 10], ['12345678', 30]),
  B(['Fucidin', 44], ['cream 2%', 44], ['fusidic acid 20 mg/g', 20], ['exp 13/2027', 10]),
  B(['made in Saudi Arabia', 90], ['SPIMACO', 40], ['Omez 20mg', 60], ['Exp SEPTEMBER 27', 10], ['lot#a12', 9]),
  B(['Otrivin Nasal Spray 0.1%', 50], ['10ml', 20], ['EXP 00/2027', 10]), B(['ab', 10], ['12', 10], ['---', 9]), [],
  'Brufen 400mg\nibuprofen\n30 tablets\nEXP 02/29\nLOT 55A', 'x', '', 'قطرة عين\nالانتهاء 05-2028', 'EXPORT 03/2027 only', 'Tab 5 mg/tab\nTABLET', '2.5 mg 2,5 MG 2.5mgs 10 μg 10µg 5 مل',
  'CO-AMOXICLAV   DUO forte plus max\nSYRUP/قطرة', 'Date of exp: 1/1/2030', 'use by JUN.2031', 'B NO: 99-AB\nexpiration date - 07.2029', 'Éxelon Patch\nExelon patch', 'ينتهي 2028.02 تشغيلة',
];
const known = ['Glucophage', 'بنادول', 'Augmentin', 'Vi'];
const cands = [['Glucophaqe', 'Augmentn', 'بنادل', 'Zyrtec', 'V', ''], ['GLUCOPHAGE XR'], []];
await writeFile(new URL('../native/app/src/test/resources/scan-expected.json', import.meta.url), JSON.stringify({
  codes: codes.map((raw) => ({ raw, out: m.parseBarcode(raw) })), texts: texts.map((input) => ({ input, out: m.parseText(input) })),
  known, match: cands.map((c) => ({ c, out: m.matchKnown(c, known) })),
}, null, 1));
