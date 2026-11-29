export function formatFileSize(bytes) {
  if (!bytes) return '0 B'
  const units = ['B', 'KB', 'MB', 'GB']
  const i = Math.floor(Math.log(bytes) / Math.log(1024))
  return `${(bytes / Math.pow(1024, i)).toFixed(1)} ${units[i]}`
}

export function formatDate(iso) {
  if (!iso) return ''
  return new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })
}

export function formatDateTime(iso) {
  if (!iso) return ''
  return new Date(iso).toLocaleString('en-IN', {
    day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  })
}

export function truncate(str, max = 50) {
  if (!str) return ''
  return str.length <= max ? str : str.slice(0, max - 3) + '...'
}

// ── File types ────────────────────────────────────────────────────────────────
// group: DOC = prose documents, SHEET = tables (rows are indexed, not paragraphs)
export const FILE_TYPE_META = {
  PDF:  { label: 'PDF',      icon: '📄', color: '#B52929', bg: '#FDEAEA', group: 'DOC' },
  DOCX: { label: 'Word',     icon: '📝', color: '#1F5FA8', bg: '#E8F1FB', group: 'DOC' },
  TXT:  { label: 'Text',     icon: '📃', color: '#4A5568', bg: '#EEF0F3', group: 'DOC' },
  MD:   { label: 'Markdown', icon: '📋', color: '#6A3FA0', bg: '#F1EAFB', group: 'DOC' },
  CSV:  { label: 'CSV',      icon: '📊', color: '#0A6E52', bg: '#E5F7F1', group: 'SHEET' },
  XLSX: { label: 'Excel',    icon: '📗', color: '#0A6E52', bg: '#E5F7F1', group: 'SHEET' },
  XLS:  { label: 'Excel',    icon: '📗', color: '#0A6E52', bg: '#E5F7F1', group: 'SHEET' },
}

export function getFileTypeMeta(fileType) {
  return FILE_TYPE_META[fileType?.toUpperCase()] ?? { label: fileType ?? 'File', icon: '📁', color: '#4A5568', bg: '#EEF0F3', group: 'DOC' }
}

export function getFileTypeIcon(fileType) {
  return getFileTypeMeta(fileType).icon
}

export const STATUS_CONFIG = {
  UPLOADING:  { label: 'Uploading',  pulse: true  },
  PROCESSING: { label: 'Processing', pulse: true  },
  READY:      { label: 'Ready',      pulse: false },
  FAILED:     { label: 'Failed',     pulse: false },
}

// The backend decides the type from the file extension, so list extensions explicitly.
// Windows reports .csv as application/vnd.ms-excel, hence the shared entry.
export const ACCEPTED_FILE_TYPES = {
  'application/pdf': ['.pdf'],
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document': ['.docx'],
  'text/plain': ['.txt'],
  'text/markdown': ['.md'],
  'text/csv': ['.csv', '.tsv'],
  'text/tab-separated-values': ['.tsv'],
  'application/vnd.ms-excel': ['.xls', '.csv'],
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet': ['.xlsx', '.xlsm'],
}

export const ACCEPTED_EXTENSIONS = '.pdf, .docx, .txt, .md, .csv, .tsv, .xlsx, .xls'

// ── Source citations (chat answers and search results) ────────────────────────
// sourceType: TEXT | TABLE_ROWS | TABLE_PROFILE. It is missing on content ingested before
// multi-source support, which is treated as TEXT.
export function formatSourceLocation(src) {
  const type = src?.sourceType
  if (type === 'TABLE_ROWS' || type === 'TABLE_PROFILE') {
    const parts = []
    if (src.sheetName && src.sheetName !== src.documentName) parts.push(`Sheet “${src.sheetName}”`)
    parts.push(type === 'TABLE_PROFILE' ? 'dataset profile' : `rows ${src.rowStart}–${src.rowEnd}`)
    return parts.join(' · ')
  }
  return src?.pageNumber ? `Page ${src.pageNumber}` : ''
}

export function formatSourceLabel(src) {
  const location = formatSourceLocation(src)
  const score = typeof src?.score === 'number' ? ` (${Math.round(src.score * 100)}%)` : ''
  return `${src?.documentName ?? 'Document'}${location ? ' · ' + location : ''}${score}`
}
