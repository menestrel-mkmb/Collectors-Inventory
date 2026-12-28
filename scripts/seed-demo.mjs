// Semeia a demo do Collector Inventory com os dados de docs/briefing/images/Transcript*.md.
// Uso: node scripts/seed-demo.mjs [--reset]
// API padrão: http://127.0.0.1:8080/api (sobrescreva com API_BASE).
import zlib from 'node:zlib';

const API_BASE = process.env.API_BASE || 'http://127.0.0.1:8080/api';
const RESET = process.argv.includes('--reset');
const DEMO_TYPE_NAMES = new Set(['Moedas', 'Cédulas']);

const DEN_OPTIONS = [
  { id: '5_cr', label: '5 CR$' },
  { id: '50_cr', label: '50 CR$' },
  { id: 'meio_cruzado', label: '½ cruzado' },
  { id: '1_cruzado', label: '1 cruzado' },
  { id: '5_cruzado', label: '5 cruzado' },
  { id: '10_cruzado', label: '10 cruzado' },
  { id: '20_cruzado', label: '20 cruzado' },
  { id: '50_cruzado', label: '50 cruzado' },
  { id: '100_cruzado', label: '100 cruzado' },
  { id: '200_cruzado', label: '200 cruzado' },
  { id: '500_cruzado', label: '500 cruzado' },
  { id: '1000_cruzado', label: '1000 cruzado' },
  { id: '5_centavos', label: '5 centavos' },
  { id: '10_centavos', label: '10 centavos' },
  { id: '20_centavos', label: '20 centavos' },
  { id: 'one_cent', label: 'One Cent' },
  { id: 'five_cents', label: 'Five Cents' },
  { id: 'one_dime', label: 'One Dime' },
  { id: 'quarter_dollar', label: 'Quarter Dollar' },
  { id: 'dollar_canada', label: 'Dollar Canada' },
];

const UNIT_OPTIONS = [
  { id: 'cruzeiro', label: 'Cruzeiro' },
  { id: 'cruzado', label: 'Cruzado' },
  { id: 'cruzeiro_real', label: 'Cruzeiro Real (CR$)' },
  { id: 'centavo', label: 'Centavo' },
  { id: 'dolar_canadense', label: 'Dólar canadense' },
];

const COUNTRY_OPTIONS = [
  { id: 'brasil', label: 'Brasil' },
  { id: 'canada', label: 'Canadá' },
];

const COUNTRY_BY_ID = Object.fromEntries(COUNTRY_OPTIONS.map((option) => [option.id, option.label]));
const UNIT_BY_ID = Object.fromEntries(UNIT_OPTIONS.map((option) => [option.id, option.label]));

// ---------------------------------------------------------------------------
// Dados extraídos de docs/briefing/images/Transcript1.md (Transcrição das 4 páginas)
// Brazilian coins — Imagens 1 e 2 (19 linhas, 94 peças)
// ---------------------------------------------------------------------------
const BRAZIL_COINS = [
  {
    name: '5 CR$ 1993 (família no verso)',
    quantity: 1,
    den: '5_cr',
    unit: 'cruzeiro_real',
    country: 'brasil',
    yearStart: 1993,
    theme: 'família no verso',
    owned: true,
    tags: ['Brasil', 'Cruzeiro Real', 'Família'],
  },
  {
    name: '½ cruzado 1979–1981 (família no verso)',
    quantity: 2,
    den: 'meio_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1979,
    yearEnd: 1981,
    theme: 'família no verso',
    paid: 300,
    owned: true,
    tags: ['Brasil', 'Cruzado', 'Família'],
  },
  {
    name: '5 cruzado 1990–1991',
    quantity: 22,
    den: '5_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1990,
    yearEnd: 1991,
    paid: 30000,
    owned: true,
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '50 cruzado 1990–1991 (família/índios no verso)',
    quantity: 6,
    den: '50_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1990,
    yearEnd: 1991,
    theme: 'família / índios no verso',
    paid: 30000,
    owned: true,
    tags: ['Brasil', 'Cruzado', 'Família'],
  },
  {
    name: '1 cruzado 1989',
    quantity: 20,
    den: '1_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1989,
    owned: true,
    notes: 'Transcrição: "20 moedas 1 cruzado 1989 c/[?] segundo [?]".',
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '10 cruzado 1981 (minha versão)',
    quantity: 6,
    den: '10_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1981,
    theme: 'minha versão',
    owned: true,
    notes: 'Lista de anos anotada abaixo da linha: 83, 84, 80, 82, 85.',
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '10 cruzado 1990–1991',
    quantity: 5,
    den: '10_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1990,
    yearEnd: 1991,
    owned: true,
    notes: 'Transcrição: "5 moedas 10 cruzado 1990-1991 c/[?] no verso".',
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '20 cruzado 1982 (figura no verso)',
    quantity: 2,
    den: '20_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1982,
    theme: 'figura no verso — São [?]',
    paid: 2000,
    owned: true,
    notes: 'Anotação "2000" ao lado da linha; trecho "São [?]" ilegível.',
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '50 cruzado 1982–1983',
    quantity: 2,
    den: '50_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1982,
    yearEnd: 1983,
    paid: 400,
    owned: true,
    notes: 'Transcrição: "2 moedas 50 cruzado 1982-1983 c/[?]".',
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '1000 cruzado 1992–1993 (peixe no verso)',
    quantity: 9,
    den: '1000_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1992,
    yearEnd: 1993,
    theme: 'peixe no verso',
    owned: true,
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '500 cruzado 1992 (tartaruga no verso)',
    quantity: 7,
    den: '500_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1992,
    theme: 'tartaruga no verso',
    owned: true,
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '20 centavos 1996 (1 folha)',
    quantity: 1,
    den: '20_centavos',
    unit: 'centavo',
    country: 'brasil',
    yearStart: 1996,
    theme: '1 folha [?]',
    owned: true,
    tags: ['Brasil', 'Centavos'],
  },
  {
    name: '100 cruzado 1988 (brasão da República)',
    quantity: 2,
    den: '100_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1988,
    theme: 'brasão da República',
    owned: true,
    tags: ['Brasil', 'Cruzado', 'República'],
  },
  {
    name: '100 cruzado 1992 (peça b/…)',
    quantity: 3,
    den: '100_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1992,
    owned: true,
    notes: 'Transcrição: "3 moedas 100 cruzado 1992 c/peça b/[?]".',
    tags: ['Brasil', 'Cruzado'],
  },
  {
    name: '5 centavos 1989',
    quantity: 1,
    den: '5_centavos',
    unit: 'centavo',
    country: 'brasil',
    yearStart: 1989,
    owned: true,
    notes: 'Transcrição: "1 moeda 5 centavos 1989 c/[?] no verso".',
    tags: ['Brasil', 'Centavos'],
  },
  {
    name: '5 centavos 1935 (anotação 1945)',
    quantity: 1,
    den: '5_centavos',
    unit: 'centavo',
    country: 'brasil',
    yearStart: 1935,
    owned: true,
    notes: 'Anotação "1945" à direita (emissão × cunhagem); trecho "[?] mundo c/[?]".',
    tags: ['Brasil', 'Centavos'],
  },
  {
    name: '10 centavos 1989 (estrela)',
    quantity: 2,
    den: '10_centavos',
    unit: 'centavo',
    country: 'brasil',
    yearStart: 1989,
    theme: 'estrela [?]',
    owned: true,
    tags: ['Brasil', 'Centavos'],
  },
  {
    name: '200 cruzado 1985 (brasão no verso)',
    quantity: 1,
    den: '200_cruzado',
    unit: 'cruzado',
    country: 'brasil',
    yearStart: 1985,
    theme: 'brasão no verso',
    owned: true,
    tags: ['Brasil', 'Cruzado', 'República'],
  },
  {
    name: '50 CR$ 1993 (tamanduá no verso)',
    quantity: 1,
    den: '50_cr',
    unit: 'cruzeiro_real',
    country: 'brasil',
    yearStart: 1993,
    theme: 'tamanduá no verso',
    owned: true,
    tags: ['Brasil', 'Cruzeiro Real'],
  },
];

// ---------------------------------------------------------------------------
// Brazilian banknotes — Imagem 1 (14 linhas, 24 peças)
// ---------------------------------------------------------------------------
const BRAZIL_BANKNOTES = [
  {
    name: '10.000 cruzado — Rio Banco',
    quantity: 3,
    face: 10000,
    theme: 'Rio Banco [?]',
    owned: true,
    notes: 'Transcrição: "3 notas 10.000 cruzado Rio Banco [?]".',
  },
  {
    name: '10.000 cruzado — Lago',
    quantity: 1,
    face: 10000,
    theme: 'Lago',
    owned: true,
    notes: 'Transcrição: "1 nota 10.000 " c/ [?] Lago".',
  },
  {
    name: '10.000 cruzado — Vitória Brasil',
    quantity: 1,
    face: 10000,
    theme: 'Vitória Brasil',
    owned: true,
    notes: 'Transcrição: "1 nota 10.000 " Vitória Brasil".',
  },
  {
    name: '500.000 cruzado — motivo ilegível',
    quantity: 4,
    face: 500000,
    owned: true,
    notes: 'Transcrição: "4 notas 500.000 cruzado [motivo ilegível]".',
  },
  {
    name: '500.000 cruzado — série A3661',
    quantity: 1,
    face: 500000,
    serial: 'A3661',
    owned: true,
    notes: 'Transcrição: "1 nota 500.000 " … A3661 (nº de série)".',
  },
  {
    name: '5000 cruzado — Cândido Portinari',
    quantity: 4,
    face: 5000,
    theme: 'Cândido Portinari',
    owned: true,
  },
  {
    name: '1000 cruzado — Barão do Rio Branco',
    quantity: 2,
    face: 1000,
    theme: 'Barão do Rio Branco',
    owned: true,
  },
  {
    name: '1000 cruzado — Cândido Rondon',
    quantity: 2,
    face: 1000,
    theme: 'Cândido Rondon',
    owned: true,
  },
  {
    name: '50.000 cruzado — Oswaldo Cruz',
    quantity: 1,
    face: 50000,
    theme: 'Oswaldo Cruz',
    owned: true,
  },
  {
    name: '50.000 cruzado — Camargo Guarnieri (?)',
    quantity: 1,
    face: 50000,
    theme: 'Camargo Guarnieri (?)',
    owned: true,
    notes: 'Transcrição: "1 nota de 50.000 cruzado [?] (Camargo Guarnieri?)".',
  },
  {
    name: '500.000 cruzado — Mário de Andrade',
    quantity: 1,
    face: 500000,
    theme: 'Mário de Andrade',
    owned: true,
  },
  {
    name: '100 cruzado — Dom Pedro',
    quantity: 1,
    face: 100,
    theme: 'Dom Pedro',
    owned: true,
    notes: 'Linha riscada no manuscrito antes deste registro.',
  },
  {
    name: '5000 cruzado — [?]',
    quantity: 1,
    face: 5000,
    owned: true,
    notes: 'Transcrição: "1 nota de 5000 cruzado [?]".',
  },
  {
    name: '50 cruzado — nova cor',
    quantity: 1,
    face: 50,
    variation: 'nova cor',
    owned: true,
    notes: 'Transcrição: "1 nota de 50 cruzado nova cor".',
  },
];

// ---------------------------------------------------------------------------
// Canadian coins — Imagens 3 e 4 (38 linhas, 53 peças)
// Colunas: Qtde · Cód · Ano · ✓ (✓ = Possuo; (T)=... em Observações; Cód em Grau técnico)
// ---------------------------------------------------------------------------
const CANADIAN_COINS = [];
const DEN_NAMES = {
  one_cent: 'One Cent',
  one_dime: 'One Dime',
  five_cents: 'Five Cents',
  quarter_dollar: 'Quarter Dollar',
  dollar_canada: 'Dollar Canada',
};

function canadian(den, year, options = {}) {
  const { qty = 1, code = '', owned = true, note = '' } = options;
  CANADIAN_COINS.push({
    name: `${DEN_NAMES[den]} ${year}`,
    quantity: qty,
    den,
    unit: 'dolar_canadense',
    country: 'canada',
    yearStart: year,
    grade: code || undefined,
    owned,
    notes: note || undefined,
    tags: ['Canadá'],
  });
}

// Imagem 3 — One Cent
canadian('one_cent', 1967, { owned: true });
canadian('one_cent', 1964, { code: 'V', owned: true });
canadian('one_cent', 1976, { code: 'V', owned: false });
canadian('one_cent', 1980, { code: 'V', owned: false, note: '(T)' });
canadian('one_cent', 1981, { code: 'V', owned: true });
canadian('one_cent', 1985, { code: 'V', owned: false });
canadian('one_cent', 1986, { qty: 3, code: 'V', owned: true, note: '(T=1999)' });
canadian('one_cent', 1989, { code: 'V', owned: true });
canadian('one_cent', 1983, { code: 'V', owned: true });
canadian('one_cent', 1990, { code: 'V', owned: true });
canadian('one_cent', 1992, { code: 'V', owned: true });
canadian('one_cent', 1993, { code: 'V', owned: true });
canadian('one_cent', 1994, { code: 'V', owned: true });
canadian('one_cent', 1997, { code: 'V', owned: true });
canadian('one_cent', 1996, { code: 'V', owned: true });
canadian('one_cent', 2000, { code: 'V', owned: true });
canadian('one_cent', 2001, { code: 'V', owned: true });
canadian('one_cent', 2003, { code: 'V', owned: true });
canadian('one_cent', 2004, { code: 'V', owned: true });
canadian('one_cent', 2006, { code: 'V', owned: true });
canadian('one_cent', 2007, { code: 'V', owned: true });
canadian('one_cent', 2008, { code: 'V', owned: true });
canadian('one_cent', 2010, { code: 'V', owned: true });
canadian('one_cent', 2011, { code: 'V', owned: true });

// Imagem 4 — One Cent, One Dime, Five Cents, Quarter Dollar, Dollar Canada
canadian('one_cent', 2012, { qty: 5, code: 'V', owned: true });
canadian('one_cent', 2013, { qty: 2, code: 'V', owned: true, note: '(T)' });
canadian('one_cent', 2014, { qty: 5, code: 'V', owned: true });

canadian('one_dime', 2004, { code: 'V', owned: true });
canadian('one_dime', 2005, { code: 'V', owned: true });
canadian('one_dime', 2006, { code: 'V', owned: true, note: '(T=2010)' });
canadian('one_dime', 2014, { qty: 2, code: 'V', owned: true });
canadian('one_dime', 2015, { qty: 3, code: 'V', owned: true });

canadian('five_cents', 1996, { qty: 2, code: 'V', owned: true, note: '(T=1995)' });
canadian('five_cents', 2013, { code: 'V', owned: true, note: '(T)' });
canadian('five_cents', 2006, { code: 'V', owned: true });

canadian('quarter_dollar', 1976, { code: 'V', owned: true });
canadian('quarter_dollar', 1996, { code: 'V', owned: true, note: '(T=2003)' });

canadian('dollar_canada', 2018, { owned: true });

// ---------------------------------------------------------------------------
// Definições dos templates
// ---------------------------------------------------------------------------
const MOEDAS_FIELDS = [
  { name: 'Denominação', fieldType: 'select', options: DEN_OPTIONS },
  { name: 'Unidade monetária', fieldType: 'select', options: UNIT_OPTIONS },
  { name: 'País', fieldType: 'select', options: COUNTRY_OPTIONS },
  { name: 'Ano início', fieldType: 'integer' },
  { name: 'Ano fim', fieldType: 'integer' },
  { name: 'Motivo/Tema', fieldType: 'text' },
  { name: 'Variante/Marca', fieldType: 'text' },
  { name: 'Grau técnico', fieldType: 'text' },
  { name: 'Possuo', fieldType: 'boolean' },
  { name: 'Valor pago', fieldType: 'decimal' },
  { name: 'Observações', fieldType: 'textarea' },
  { name: 'Tags', fieldType: 'tags' },
];

const CEDULAS_FIELDS = [
  { name: 'Valor facial', fieldType: 'decimal' },
  { name: 'Personagem/Tema', fieldType: 'text' },
  { name: 'Banco emissor', fieldType: 'text' },
  { name: 'Nº de série', fieldType: 'text' },
  { name: 'Variação', fieldType: 'text' },
  { name: 'Grau técnico', fieldType: 'text' },
  { name: 'Possuo', fieldType: 'boolean' },
  { name: 'Valor pago', fieldType: 'decimal' },
  { name: 'Observações', fieldType: 'textarea' },
  { name: 'Tags', fieldType: 'tags' },
];

const TAGS = ['Brasil', 'Canadá', 'Cruzado', 'Cruzeiro Real', 'Centavos', 'República', 'Família'];

// ---------------------------------------------------------------------------
// HTTP helpers
// ---------------------------------------------------------------------------
async function api(path, { method = 'GET', json, form } = {}) {
  const headers = {};
  let body;
  if (json !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(json);
  } else if (form) {
    body = form;
  }
  const response = await fetch(`${API_BASE}${path}`, { method, headers, body });
  const text = await response.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = text;
    }
  }
  if (!response.ok) {
    const summary =
      data && typeof data === 'object'
        ? `${data.code || response.status} ${data.message || ''}`.trim()
        : String(data || response.statusText);
    const error = new Error(`API ${method} ${path} -> ${response.status} ${summary}`);
    error.status = response.status;
    error.body = data;
    throw error;
  }
  return data;
}

// ---------------------------------------------------------------------------
// PNG placeholder (sem dependências, via zlib)
// ---------------------------------------------------------------------------
const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n += 1) {
    let c = n;
    for (let k = 0; k < 8; k += 1) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    table[n] = c >>> 0;
  }
  return table;
})();

function crc32(buffer) {
  let c = 0xffffffff;
  for (const byte of buffer) c = CRC_TABLE[(c ^ byte) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const typeBuffer = Buffer.from(type, 'ascii');
  const length = Buffer.alloc(4);
  length.writeUInt32BE(data.length, 0);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(Buffer.concat([typeBuffer, data])), 0);
  return Buffer.concat([length, typeBuffer, data, crc]);
}

function makePlaceholderPng(seed, typeName, viewName) {
  const width = 200;
  const height = 150;
  const palettes = {
    Moedas: [
      [31, 77, 70],
      [138, 90, 0],
      [78, 94, 110],
      [148, 72, 54],
    ],
    Cédulas: [
      [31, 61, 90],
      [120, 88, 56],
      [74, 93, 68],
      [110, 62, 84],
    ],
  };
  const palette = palettes[typeName] || palettes.Moedas;
  const base = palette[seed % palette.length];
  const dark = base.map((channel) => Math.round(channel * 0.55));
  const lightFactor = viewName === 'Anverso' ? 1.16 : 0.82;
  const raw = Buffer.alloc((width * 3 + 1) * height);
  const border = 5;

  for (let y = 0; y < height; y += 1) {
    const rowStart = y * (width * 3 + 1);
    raw[rowStart] = 0;
    for (let x = 0; x < width; x += 1) {
      const offset = rowStart + 1 + x * 3;
      const isBorder =
        x < border || x >= width - border || y < border || y >= height - border;
      const isInnerBorder =
        x === border + 3 ||
        x === width - border - 4 ||
        y === border + 3 ||
        y === height - border - 4;
      const isBand = Math.abs(x - y - ((seed % 5) - 2) * 10) < 7;
      let color;
      if (isBorder) {
        color = dark;
      } else if (isInnerBorder || isBand) {
        color = base.map((channel, index) =>
          Math.max(0, Math.min(255, Math.round(channel * (index % 2 === 0 ? 0.8 : 1.05)))),
        );
      } else {
        const gradient = 0.9 + (y / height) * 0.16;
        color = base.map((channel) =>
          Math.max(0, Math.min(255, Math.round(channel * gradient * lightFactor))),
        );
      }
      raw[offset] = color[0];
      raw[offset + 1] = color[1];
      raw[offset + 2] = color[2];
    }
  }

  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 2; // RGB
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;
  const idat = zlib.deflateSync(raw, { level: 9 });
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', idat),
    pngChunk('IEND', Buffer.alloc(0)),
  ]);
}

// ---------------------------------------------------------------------------
// Seed
// ---------------------------------------------------------------------------
async function main() {
  const health = await api('/health');
  if (health.status !== 'ok') throw new Error(`Healthcheck não está ok: ${JSON.stringify(health)}`);

  const existingTypes = await api('/collection-types');
  const conflicts = existingTypes.filter((type) => DEMO_TYPE_NAMES.has(type.name));
  if (conflicts.length > 0) {
    if (!RESET) {
      console.error(
        `Já existem tipos chamados ${conflicts.map((type) => `"${type.name}" (${type.itemCount} itens)`).join(', ')}. ` +
          'Use --reset para excluí-los e recriar a demo (somente esses dois tipos serão afetados).',
      );
      process.exit(1);
    }
    for (const type of conflicts) {
      const result = await api(`/collection-types/${type.id}?force=true`, { method: 'DELETE' });
      console.log(
        `--reset: tipo "${type.name}" excluído (${result.deletedItems} itens, ${result.deletedObjects} objetos).`,
      );
    }
  }

  console.log(`Criando demo em ${API_BASE} ...`);

  // Tags globais (reaproveita existentes)
  const tagIds = new Map();
  for (const tagName of TAGS) {
    try {
      const created = await api('/tags', { method: 'POST', json: { name: tagName } });
      tagIds.set(tagName, created.id);
    } catch (error) {
      if (error.status !== 409) throw error;
      const existing = error.body?.details?.[0]?.existing;
      if (existing?.id) {
        tagIds.set(tagName, existing.id);
      } else {
        const all = await api('/tags');
        const found = all.find((tag) => tag.name.toLowerCase() === tagName.toLowerCase());
        if (!found) throw error;
        tagIds.set(tagName, found.id);
      }
    }
  }
  console.log(`Tags prontas: ${TAGS.length}.`);

  async function createTypeWithTemplate(name, description, fieldDefs) {
    const type = await api('/collection-types', { method: 'POST', json: { name, description } });
    const fieldIds = new Map(type.fields.map((field) => [field.name, field.id]));
    const createdFields = [];
    for (const def of fieldDefs) {
      const field = await api(`/collection-types/${type.id}/fields`, { method: 'POST', json: def });
      fieldIds.set(field.name, field.id);
      createdFields.push(field);
    }
    const principal = type.imageViews[0];
    await api(`/collection-types/${type.id}/image-views/${principal.id}`, {
      method: 'PUT',
      json: { name: 'Anverso' },
    });
    const verso = await api(`/collection-types/${type.id}/image-views`, {
      method: 'POST',
      json: { name: 'Verso' },
    });
    return {
      id: type.id,
      name,
      fields: fieldIds,
      fieldCount: createdFields.length,
      viewAnverso: principal.id,
      viewVerso: verso.id,
    };
  }

  const moedas = await createTypeWithTemplate(
    'Moedas',
    'Demo criada a partir de docs/briefing/images/Transcript*.md (moedas do Brasil e do Canadá)',
    MOEDAS_FIELDS,
  );
  console.log(`Tipo "Moedas" criado com ${moedas.fieldCount} campos e views Anverso/Verso.`);

  const cedulas = await createTypeWithTemplate(
    'Cédulas',
    'Demo criada a partir de docs/briefing/images/Transcript*.md (cédulas brasileiras)',
    CEDULAS_FIELDS,
  );
  console.log(`Tipo "Cédulas" criado com ${cedulas.fieldCount} campos e views Anverso/Verso.`);

  function moedasCustomData(item) {
    const map = {
      den: 'Denominação',
      unit: 'Unidade monetária',
      country: 'País',
      yearStart: 'Ano início',
      yearEnd: 'Ano fim',
      theme: 'Motivo/Tema',
      variant: 'Variante/Marca',
      grade: 'Grau técnico',
      owned: 'Possuo',
      paid: 'Valor pago',
      notes: 'Observações',
    };
    const data = {};
    for (const [key, fieldName] of Object.entries(map)) {
      if (item[key] !== undefined && item[key] !== null) {
        data[moedas.fields.get(fieldName)] = item[key];
      }
    }
    if (item.tags && item.tags.length > 0) {
      data[moedas.fields.get('Tags')] = item.tags.map((tag) => {
        const id = tagIds.get(tag);
        if (!id) throw new Error(`Tag desconhecida: ${tag}`);
        return id;
      });
    }
    return data;
  }

  function cedulasCustomData(item) {
    const map = {
      face: 'Valor facial',
      theme: 'Personagem/Tema',
      bank: 'Banco emissor',
      serial: 'Nº de série',
      variation: 'Variação',
      grade: 'Grau técnico',
      owned: 'Possuo',
      paid: 'Valor pago',
      notes: 'Observações',
    };
    const data = {};
    for (const [key, fieldName] of Object.entries(map)) {
      if (item[key] !== undefined && item[key] !== null) {
        data[cedulas.fields.get(fieldName)] = item[key];
      }
    }
    if (item.tags && item.tags.length > 0) {
      data[cedulas.fields.get('Tags')] = item.tags.map((tag) => {
        const id = tagIds.get(tag);
        if (!id) throw new Error(`Tag desconhecida: ${tag}`);
        return id;
      });
    }
    return data;
  }

  const allItems = [
    ...BRAZIL_COINS.map((item) => ({ ...item, kind: 'moedas' })),
    ...BRAZIL_BANKNOTES.map((item) => ({
      ...item,
      kind: 'cedulas',
      tags: item.tags ?? ['Brasil'],
      unit: undefined,
    })),
    ...CANADIAN_COINS.map((item) => ({ ...item, kind: 'moedas' })),
  ];

  let createdItems = 0;
  let createdPieces = 0;
  let uploadedImages = 0;

  for (let index = 0; index < allItems.length; index += 1) {
    const item = allItems[index];
    const isMoedas = item.kind === 'moedas';
    const type = isMoedas ? moedas : cedulas;
    const payload = {
      collectionTypeId: type.id,
      name: item.name,
      quantity: item.quantity ?? 1,
      customData: isMoedas ? moedasCustomData(item) : cedulasCustomData(item),
    };
    const form = new FormData();
    form.set('payload', JSON.stringify(payload));
    const pngOptions = { type: 'image/png' };
    form.set(
      `image_${type.viewAnverso}`,
      new Blob([makePlaceholderPng(index * 2 + 1, type.name, 'Anverso')], pngOptions),
      'anverso.png',
    );
    form.set(
      `image_${type.viewVerso}`,
      new Blob([makePlaceholderPng(index * 2 + 2, type.name, 'Verso')], pngOptions),
      'verso.png',
    );
    try {
      await api('/items', { method: 'POST', form });
    } catch (error) {
      console.error(`Falha ao criar "${item.name}" (${type.name}): ${error.message}`);
      if (error.body) console.error(JSON.stringify(error.body));
      throw error;
    }
    createdItems += 1;
    createdPieces += payload.quantity;
    uploadedImages += 2;
    if (createdItems === 1 || createdItems === allItems.length || createdItems % 10 === 0) {
      console.log(`Itens criados: ${createdItems}/${allItems.length}`);
    }
  }

  // Confirmação rápida via API
  const moedasCheck = await api(`/items?collectionTypeId=${moedas.id}&pageSize=1`);
  const cedulasCheck = await api(`/items?collectionTypeId=${cedulas.id}&pageSize=1`);
  console.log('---');
  console.log('Demo criada com sucesso:');
  console.log(`  Moedas:  ${moedasCheck.meta.totalItems} itens · ${moedasCheck.meta.totalQuantity} peças`);
  console.log(`  Cédulas: ${cedulasCheck.meta.totalItems} itens · ${cedulasCheck.meta.totalQuantity} peças`);
  console.log(
    `  Total:   ${createdItems} itens · ${createdPieces} peças · ${uploadedImages} imagens placeholder`,
  );
  console.log(`  Tags:    ${TAGS.join(', ')}`);
}

main().catch((error) => {
  console.error(error instanceof Error ? error.message : String(error));
  process.exit(1);
});
