// استخراج معلومات الدواء من الباركود ومن النص المقروء من العلبة.
// هذا الملف منطق صافٍ بدون واجهة، عشان نقدر نجرّبه على نصوص ورموز مختلفة.

const pad = (n) => String(n).padStart(2, '0');
const lastDay = (y, m) => new Date(y, m, 0).getDate();

/* =========================================================
   ١) الباركود: GS1 DataMatrix (الرمز المربع على علب الأدوية في السعودية)
   المعرّفات المهمة: 01 = GTIN، 17 = تاريخ الانتهاء YYMMDD، 10 = رقم التشغيلة، 21 = الرقم التسلسلي
   ========================================================= */

const GS = '\x1d';
const FIXED = { '00': 18, '01': 14, '02': 14, '03': 14, '11': 6, '12': 6, '13': 6, '15': 6, '16': 6, '17': 6, '20': 2 };
// المعرّفات متغيرة الطول، الأطول أولاً عشان ما يلتبس 240 مع 24
const VARIABLE = ['7003', '240', '241', '250', '251', '253', '254', '400', '710', '711', '712', '713', '714', '10', '21', '22', '30', '37', '90', '91', '92', '93', '94', '95', '96', '97', '98', '99'];

// خانة التحقق في GTIN (معيار GS1)
export function validGtin(code) {
  if (!/^\d{8,14}$/.test(code)) return false;
  const d = code.padStart(14, '0').split('').map(Number);
  const sum = d.slice(0, 13).reduce((s, n, i) => s + n * (i % 2 === 0 ? 3 : 1), 0);
  return (10 - (sum % 10)) % 10 === d[13];
}

// YYMMDD → YYYY-MM-DD. اليوم 00 يعني آخر يوم في الشهر
export function gs1Date(v) {
  if (!/^\d{6}$/.test(v || '')) return null;
  const y = 2000 + Number(v.slice(0, 2));
  const m = Number(v.slice(2, 4));
  let d = Number(v.slice(4, 6));
  if (m < 1 || m > 12 || d > 31) return null;
  if (d === 0) d = lastDay(y, m);
  return `${y}-${pad(m)}-${pad(d)}`;
}

export function parseGS1(raw) {
  if (!raw) return null;
  let s = String(raw).trim().replace(/^\](d2|C1|Q3|e0|d1)/, '');
  const f = {};

  if (/^\(\d{2,4}\)/.test(s)) {
    // الشكل المقروء للإنسان: (01)06285074000123(17)270331(10)AB12
    for (const m of s.matchAll(/\((\d{2,4})\)([^()]*)/g)) f[m[1]] = m[2].trim();
  } else {
    // الشكل الخام: بدون أقواس، والحقول متغيرة الطول تنتهي بالرمز GS
    s = s.replace(/^\x1d+/, '');
    let i = 0;
    while (i < s.length) {
      const two = s.slice(i, i + 2);
      if (FIXED[two] != null) {
        f[two] = s.slice(i + 2, i + 2 + FIXED[two]);
        i += 2 + FIXED[two];
        if (s[i] === GS) i++;
        continue;
      }
      const ai = VARIABLE.find((a) => s.startsWith(a, i));
      if (!ai) break;
      let end = s.indexOf(GS, i + ai.length);
      if (end < 0) end = s.length;
      f[ai] = s.slice(i + ai.length, end);
      i = end + 1;
    }
  }
  const gtin = f['01'] && validGtin(f['01']) ? f['01'] : null;
  const expiry = gs1Date(f['17']);
  if (!gtin && !expiry) return null;
  return { gtin, expiry, batch: f['10'] || null, serial: f['21'] || null };
}

// أي باركود: رمز GS1 مربع، أو باركود خطي عادي (EAN-13) فيه GTIN فقط
export function parseBarcode(raw) {
  const s = String(raw || '').trim();
  if (/^\d{8,14}$/.test(s)) return validGtin(s) ? { gtin: s.padStart(14, '0'), expiry: null, batch: null, serial: null } : null;
  return parseGS1(s);
}

/* =========================================================
   ٢) النص المقروء من العلبة
   ========================================================= */

const MONTHS = { jan: 1, feb: 2, mar: 3, apr: 4, may: 5, jun: 6, jul: 7, aug: 8, sep: 9, oct: 10, nov: 11, dec: 12 };

const FORM_WORDS = [
  ['tablet', /\b(tablets?|tabs?|caplets?|film[- ]coated)\b|أقراص|قرص|حبوب/i],
  ['capsule', /\b(capsules?|caps)\b|كبسولات|كبسولة/i],
  ['syrup', /\b(syrup|suspension|oral solution|elixir)\b|شراب|معلق/i],
  ['injection', /\b(injection|injectable|vials?|ampoules?|pre-?filled|pen)\b|حقن|إبرة|ابرة/i],
  ['drops', /\b(drops?|eye drops|ear drops)\b|قطرة|نقط/i],
  ['inhaler', /\b(inhaler|inhalation|spray|puffs?|nebuli[sz]er)\b|بخاخ|استنشاق/i],
  ['cream', /\b(cream|ointment|gel|lotion)\b|مرهم|كريم|جل/i],
];

// كلمات تدل إن السطر مو اسم الدواء
const NOT_NAME = /تاريخ|الانتهاء|التشغيلة|الإنتاج|يحفظ|بعيدا|الأطفال|أقراص|كبسولات|شراب|علبة|\b(date|caplets?|powder|suspension|solution|syrup|cream|ointment|drops?|injection|exp|expiry|lot|batch|mfg|mfd|manufactur|store|storage|keep|reach|children|temperature|below|above|protect|light|moisture|www|http|rx|only|each|contains?|tablets?|capsules?|film|coated|oral|use|dose|dosage|see|leaflet|read|pharma|pharmaceuticals?|ltd|inc|llc|gmbh|company|co\.|saudi|arabia|ksa|made in|marketed|distributed|registered|reg\.?|no\.?|price|sr|sar|barcode|gtin|sn|serial|for|by|and|the|of|with)\b/i;

const STRENGTH = /(\d+(?:[.,]\d+)?)\s?(mg|mcg|µg|μg|g|ml|iu|units?|%|ملغ|مجم|مل)(?:\s?\/\s?(\d+(?:[.,]\d+)?)?\s?(ml|g|dose|tab|مل))?(?![a-z])/gi;

const normUnit = (u) => ({ 'µg': 'mcg', 'μg': 'mcg', iu: 'IU', unit: 'units', units: 'units', 'ملغ': 'mg', 'مجم': 'mg', 'مل': 'ml' }[u.toLowerCase()] || u.toLowerCase());

// «50,000 IU» آلاف، مو 50. والفاصلة مع رقم أو رقمين كسر («2,5 mg»)
const toNum = (s) => (/^[1-9]\d{0,2},\d{3}$/.test(s) ? s.replace(',', '') : s.replace(',', '.'));

function findStrengths(text) {
  const out = [];
  for (const m of text.matchAll(STRENGTH)) {
    const num = toNum(m[1]);
    let s = `${num} ${normUnit(m[2])}`;
    if (m[4]) s += `/${m[3] ? `${toNum(m[3])} ` : ''}${normUnit(m[4])}`;
    if (!out.includes(s)) out.push(s);
  }
  return out;
}

function toIso(y, m, d) {
  if (y < 100) y += 2000;
  if (m < 1 || m > 12 || y < 2000 || y > 2100) return null;
  const day = d && d >= 1 && d <= lastDay(y, m) ? d : lastDay(y, m);
  return `${y}-${pad(m)}-${pad(day)}`;
}

// تاريخ الانتهاء المكتوب على العلبة: EXP 03/2027، Exp: 2027-03، EXP MAR 2027، EXP 31.03.27
export function findExpiry(text) {
  const label = String.raw`(?:\bexp(?:iry|iration)?\b\.?(?:\s*date)?|\buse\s*(?:by|before)|\bbest\s*before|تاريخ\s*الانتهاء|الانتهاء|ينتهي|ت\.\s*ا\.?)`;
  const after = new RegExp(`${label}\\s*[:.\\-]?\\s*([^\\n]{0,24})`, 'gi');
  for (const m of text.matchAll(after)) {
    const iso = expiryValue(m[1]);
    if (iso) return iso;
  }
  return null;
}

function expiryValue(v) {
  let r;
  if ((r = v.match(/^(\d{1,2})\s*[/\-.]\s*(\d{1,2})\s*[/\-.]\s*(\d{2,4})/))) return toIso(+r[3], +r[2], +r[1]);
  if ((r = v.match(/^(\d{4})\s*[/\-.]\s*(\d{1,2})/))) return toIso(+r[1], +r[2]);
  if ((r = v.match(/^(\d{1,2})\s*[/\-.]\s*(\d{2,4})/))) return toIso(+r[2], +r[1]);
  if ((r = v.match(/^([a-z]{3})[a-z]*\.?\s*[/\-.]?\s*(\d{2,4})/i)) && MONTHS[r[1].toLowerCase()]) return toIso(+r[2], MONTHS[r[1].toLowerCase()]);
  return null;
}

export function findBatch(text) {
  const m = text.match(/(?:\blot\b|\bbatch\b|\bb\.?\s?no\b|رقم\s*التشغيلة|التشغيلة)\s*(?:no\.?|number|#)?\s*[:.#]?\s*([A-Z0-9][A-Z0-9\-]{2,19})/i);
  return m ? m[1].toUpperCase() : null;
}

const titleCase = (s) => (s === s.toUpperCase() && /[A-Z]/.test(s)
  ? s.toLowerCase().replace(/(^|[\s\-])([a-z])/g, (_, a, b) => a + b.toUpperCase()) : s);

// المرشحين لاسم الدواء: السطر الأكبر خطاً والأقرب للأعلى، بدون أرقام ولا كلمات عامة
function nameCandidates(lines) {
  const maxH = Math.max(1, ...lines.map((l) => l.height || 0));
  const scored = [];
  for (const l of lines) {
    let t = l.text.replace(STRENGTH, ' ').replace(/[®™©]/g, '').replace(/\s+/g, ' ').trim();
    t = t.replace(/^[^A-Za-zÀ-ɏ؀-ۿ]+|[^A-Za-zÀ-ɏ؀-ۿ]+$/g, '');
    const letters = (t.match(/[A-Za-zÀ-ɏ؀-ۿ]/g) || []).length;
    if (letters < 3 || t.length > 32) continue;
    if (NOT_NAME.test(t) && t.split(' ').length > 1) {
      // «Glucophage tablets» → «Glucophage»
      t = t.split(' ').filter((w) => !NOT_NAME.test(w)).join(' ');
      if ((t.match(/[A-Za-zÀ-ɏ؀-ۿ]/g) || []).length < 3) continue;
    } else if (NOT_NAME.test(t)) continue;
    if (/\d{3,}/.test(t)) continue;
    const words = t.split(' ').length;
    let score = (l.height || 0) / maxH * 3;
    score += Math.max(0, 1.5 - l.order * 0.15);
    if (t === t.toUpperCase() && /[A-Z]/.test(t)) score += 0.8;
    if (words <= 2) score += 0.7;
    if (words > 3) score -= 1;
    scored.push({ name: titleCase(t), score });
  }
  const seen = new Set();
  return scored.sort((a, b) => b.score - a.score)
    .filter((c) => { const k = c.name.toLowerCase(); if (seen.has(k)) return false; seen.add(k); return true; })
    .slice(0, 4).map((c) => c.name);
}

// input: نص كامل، أو قائمة كتل [{ text, height }] من قارئ النص
const toLatinDigits = (t) => String(t).replace(/[\u0660-\u0669]/g, (c) => c.charCodeAt(0) - 0x0660).replace(/[\u06F0-\u06F9]/g, (c) => c.charCodeAt(0) - 0x06F0);

export function parseText(input) {
  if (typeof input === 'string') input = toLatinDigits(input);
  else input = (input || []).map((b) => ({ ...b, text: toLatinDigits(b.text) }));
  const blocks = typeof input === 'string'
    ? input.split(/\n+/).map((text) => ({ text, height: 0 }))
    : (input || []).flatMap((b) => String(b.text).split(/\n+/).map((text) => ({ text, height: b.height || 0 })));
  const lines = blocks.map((b, order) => ({ text: b.text.replace(/\s+/g, ' ').trim(), height: b.height, order })).filter((l) => l.text);
  const all = lines.map((l) => l.text).join('\n');
  const strengths = findStrengths(all);
  return {
    names: nameCandidates(lines),
    strengths,
    form: (FORM_WORDS.find(([, re]) => re.test(all)) || [null])[0],
    expiry: findExpiry(all),
    batch: findBatch(all),
  };
}

/* =========================================================
   ٣) مطابقة الأسماء مع أسماء معروفة (أدويتك السابقة + قائمة الأدوية إن وُجدت)
   ========================================================= */

function lev(a, b) {
  const dp = Array.from({ length: b.length + 1 }, (_, i) => i);
  for (let i = 1; i <= a.length; i++) {
    let prev = dp[0]; dp[0] = i;
    for (let j = 1; j <= b.length; j++) {
      const tmp = dp[j];
      dp[j] = Math.min(dp[j] + 1, dp[j - 1] + 1, prev + (a[i - 1] === b[j - 1] ? 0 : 1));
      prev = tmp;
    }
  }
  return dp[b.length];
}
const key = (s) => s.toLowerCase().replace(/[^a-z؀-ۿ]/g, '');

// يصحح أخطاء القراءة البسيطة: «Glucophaqe» → «Glucophage»
export function matchKnown(candidates, known) {
  const list = known.map((n) => ({ n, k: key(n) })).filter((x) => x.k.length >= 3);
  return candidates.map((c) => {
    const ck = key(c);
    let best = null;
    for (const x of list) {
      const sim = 1 - lev(ck, x.k) / Math.max(ck.length, x.k.length);
      if (sim >= 0.78 && (!best || sim > best.sim)) best = { name: x.n, sim };
    }
    return best ? { name: best.name, known: true } : { name: c, known: false };
  });
}

/* ---------- دمج نتائج أكثر من صورة ---------- */

export function mergeResults(a, b) {
  const uniq = (x, y) => [...new Set([...(x || []), ...(y || [])])];
  return {
    names: uniq(a.names, b.names).slice(0, 5),
    strengths: uniq(a.strengths, b.strengths),
    form: a.form || b.form || null,
    expiry: b.expiry || a.expiry || null,
    batch: b.batch || a.batch || null,
    gtin: b.gtin || a.gtin || null,
  };
}
