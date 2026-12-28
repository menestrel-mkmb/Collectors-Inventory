// Smoke test da API do Collector Inventory (usa apenas Node 22+ e a stack no ar).
// Uso: node scripts/smoke.mjs   (API padrão: http://127.0.0.1:8080/api)
const BASE = process.env.API_BASE || 'http://127.0.0.1:8080/api';
const ORIGIN = new URL(BASE).origin;
const SUFFIX = Date.now().toString(36);
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAQAAAAECAIAAAAmkwkpAAAAFUlEQVR4nGP8z8DAwMDAxMDAwMDAAAANHQEDasKb6QAAAABJRU5ErkJggg==',
  'base64',
);

function assert(condition, message) {
  if (!condition) throw new Error(`Falha no smoke test: ${message}`);
}

async function req(path, options = {}) {
  const response = await fetch(`${BASE}${path}`, options);
  const text = await response.text();
  let body = null;
  try {
    body = text ? JSON.parse(text) : null;
  } catch {
    body = text;
  }
  return { status: response.status, body, headers: response.headers };
}

function json(path, method, payload) {
  return req(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: payload === undefined ? undefined : JSON.stringify(payload),
  });
}

function pngFile(name = 'img.png') {
  return new File([PNG], name, { type: 'image/png' });
}

async function main() {
  const health = await req('/health');
  assert(health.status === 200 && health.body?.status === 'ok', 'health deve retornar 200 ok');
  console.log('health ok');

  const created = await json('/collection-types', 'POST', {
    name: `HQ Smoke ${SUFFIX}`,
    description: 'Tipo criado pelo smoke test',
  });
  assert(created.status === 201, 'criar tipo');
  const type = created.body;
  assert(type.fields.length === 2, 'dois campos de sistema semeados');
  assert(type.imageViews.length === 1, 'view Principal semeada');
  console.log('collection type criado', type.id);

  const fieldPayloads = [
    {
      name: 'Distribuidora',
      fieldType: 'select',
      options: [
        { id: 'marvel', label: 'Marvel' },
        { id: 'dc', label: 'DC' },
      ],
    },
    { name: 'Super-heróis', fieldType: 'tags' },
    { name: 'Nota CGC', fieldType: 'decimal' },
    { name: 'Ano', fieldType: 'integer' },
    { name: 'Possuo', fieldType: 'boolean' },
  ];
  const fields = {};
  for (const payload of fieldPayloads) {
    const result = await json(`/collection-types/${type.id}/fields`, 'POST', payload);
    assert(result.status === 201, `criar campo ${payload.name}`);
    fields[payload.name] = result.body;
  }

  const view2 = await json(`/collection-types/${type.id}/image-views`, 'POST', { name: 'Verso' });
  assert(view2.status === 201, 'criar view Verso');
  const viewId1 = type.imageViews[0].id;

  const tagA = await json('/tags', 'POST', { name: `Homem-Aranha ${SUFFIX}` });
  const tagB = await json('/tags', 'POST', { name: `Venom ${SUFFIX}` });
  assert(tagA.status === 201 && tagB.status === 201, 'criar tags');
  const tagDup = await json('/tags', 'POST', { name: `homem-aranha ${SUFFIX}` });
  assert(tagDup.status === 409 && tagDup.body.code === 'TAG_EXISTS', 'tag duplicada 409');
  assert(tagDup.body.details[0].existing.id === tagA.body.id, 'tag existente nos details');

  const customData = {
    [fields['Distribuidora'].id]: 'marvel',
    [fields['Super-heróis'].id]: [tagA.body.id, tagB.body.id],
    [fields['Nota CGC'].id]: 9.8,
    [fields['Ano'].id]: 1990,
    [fields['Possuo'].id]: false,
  };
  const payload = {
    collectionTypeId: type.id,
    name: 'Amazing Spider-Man #300',
    quantity: 2,
    customData,
  };
  const form = new FormData();
  form.set('payload', JSON.stringify(payload));
  form.set(`image_${viewId1}`, pngFile('capa.png'));
  form.set(`image_${view2.body.id}`, pngFile('verso.png'));
  const itemRes = await req('/items', { method: 'POST', body: form });
  assert(itemRes.status === 201, 'criar item multipart');
  const item = itemRes.body;
  assert(item.images.length === 2 && item.thumbnailUrl, 'duas imagens e thumbnail');
  assert(item.tags.length === 2, 'tags do item');
  assert(item.customData[fields['Possuo'].id] === false, 'booleano false preservado');

  const missing = new FormData();
  missing.set('payload', JSON.stringify({ ...payload, name: 'Sem imagem' }));
  missing.set(`image_${viewId1}`, pngFile());
  const missingRes = await req('/items', { method: 'POST', body: missing });
  assert(
    missingRes.status === 400 &&
      missingRes.body.details.some(
        (detail) => detail.field === `image_${view2.body.id}` && detail.code === 'IMAGE_REQUIRED',
      ),
    'imagem obrigatória por view',
  );

  const list = await req(`/items?collectionTypeId=${type.id}`);
  assert(list.status === 200 && list.body.meta.totalItems === 1, 'listar itens');
  assert(list.body.meta.totalQuantity === 2, 'somar quantidade');

  const filters = [
    { fieldId: fields['Nota CGC'].id, op: 'gte', value: 9.5 },
    { fieldId: fields['Super-heróis'].id, op: 'contains', value: tagA.body.id },
    { fieldId: fields['Possuo'].id, op: 'eq', value: false },
  ];
  const filtered = await req(
    `/items?collectionTypeId=${type.id}&filters=${encodeURIComponent(JSON.stringify(filters))}`,
  );
  assert(filtered.status === 200 && filtered.body.meta.totalItems === 1, 'filtros dinâmicos');

  const image = await fetch(`${ORIGIN}${item.thumbnailUrl}`);
  assert(image.status === 200 && image.headers.get('content-type') === 'image/png', 'stream da imagem');
  const etag = image.headers.get('etag');
  await image.arrayBuffer();
  const notModified = await fetch(`${ORIGIN}${item.thumbnailUrl}`, {
    headers: { 'If-None-Match': etag },
  });
  assert(notModified.status === 304, 'ETag 304');

  const updated = await json(`/items/${item.id}`, 'PUT', {
    ...payload,
    quantity: 3,
    customData: { ...customData, [fields['Nota CGC'].id]: 9.0 },
  });
  assert(updated.status === 200 && updated.body.quantity === 3, 'atualizar item via JSON');

  const optionBlocked = await json(
    `/collection-types/${type.id}/fields/${fields['Distribuidora'].id}`,
    'PUT',
    { options: [{ id: 'dc', label: 'DC' }] },
  );
  assert(
    optionBlocked.status === 409 && optionBlocked.body.code === 'SELECT_OPTION_IN_USE',
    'bloquear remoção de opção em uso',
  );

  const systemDelete = await req(`/collection-types/${type.id}/fields/${type.fields[0].id}`, {
    method: 'DELETE',
  });
  assert(systemDelete.status === 409 && systemDelete.body.code === 'SYSTEM_FIELD_LOCKED', 'campo de sistema');

  const forceBlocked = await req(`/collection-types/${type.id}`, { method: 'DELETE' });
  assert(
    forceBlocked.status === 409 && forceBlocked.body.code === 'COLLECTION_TYPE_HAS_ITEMS',
    'bloqueio de exclusão de tipo com itens',
  );
  const forced = await req(`/collection-types/${type.id}?force=true`, { method: 'DELETE' });
  assert(
    forced.status === 200 &&
      forced.body.deleted &&
      forced.body.deletedObjects === 2 &&
      forced.body.failedObjects === 0,
    'exclusão forçada remove itens e objetos',
  );
  console.log('SMOKE OK');
}

main().catch((error) => {
  console.error(error instanceof Error ? error.message : error);
  process.exit(1);
});
