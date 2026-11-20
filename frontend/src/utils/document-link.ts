/** Only positive, safe integer IDs may become document-record links. */
export function parseDocumentRecordId(value: unknown): number | null {
  if (typeof value !== 'number' && typeof value !== 'string') return null
  if (typeof value === 'string' && !/^\d+$/.test(value)) return null
  const id = Number(value)
  return Number.isSafeInteger(id) && id > 0 ? id : null
}

export function documentRecordLocation(groupId: unknown, documentId: unknown) {
  const group = parseDocumentRecordId(groupId)
  const document = parseDocumentRecordId(documentId)
  if (group === null || document === null) return null
  return { path: '/documents', query: { groupId: String(group), documentId: String(document) } }
}
