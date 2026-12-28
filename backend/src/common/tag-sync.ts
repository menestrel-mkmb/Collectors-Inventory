import { FieldDefinition, Prisma } from '@prisma/client';

export async function syncItemTags(
  tx: Prisma.TransactionClient,
  itemId: number,
  fields: FieldDefinition[],
  customData: Record<string, unknown>,
): Promise<void> {
  const tagFieldIds = fields
    .filter((field) => field.fieldType === 'tags')
    .map((field) => String(field.id));
  const ids = new Set<number>();
  for (const key of tagFieldIds) {
    const value = customData[key];
    if (Array.isArray(value)) {
      for (const item of value) {
        if (typeof item === 'number' && Number.isInteger(item) && item > 0) ids.add(item);
      }
    }
  }
  await tx.itemTag.deleteMany({ where: { itemId } });
  if (ids.size > 0) {
    await tx.itemTag.createMany({
      data: Array.from(ids).map((tagId) => ({ itemId, tagId })),
      skipDuplicates: true,
    });
  }
}
