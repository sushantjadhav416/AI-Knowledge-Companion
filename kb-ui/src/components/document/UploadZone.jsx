import { useCallback, useRef, useState } from 'react'
import { useDropzone } from 'react-dropzone'
import { Box, Typography, LinearProgress, Button, Chip, Stack, IconButton } from '@mui/material'
import { CloudUpload, CheckCircle, ErrorOutline, HourglassEmpty, Close } from '@mui/icons-material'
import { useUploadDocument } from '../../hooks/useDocuments'
import FileTypeBadge from '../common/FileTypeBadge'
import {
  ACCEPTED_FILE_TYPES, ACCEPTED_EXTENSIONS, FILE_TYPE_META, formatFileSize,
} from '../../utils'

const MAX_BYTES = 50 * 1024 * 1024

function extensionType(name) {
  const ext = name.split('.').pop()?.toUpperCase()
  if (ext === 'TSV') return 'CSV'
  if (ext === 'XLSM') return 'XLSX'
  return FILE_TYPE_META[ext] ? ext : null
}

export default function UploadZone({ onSuccess }) {
  const { mutateAsync: upload } = useUploadDocument()
  const [queue, setQueue] = useState([])
  const idCounter = useRef(0)

  const busy = queue.some(i => i.status === 'waiting' || i.status === 'uploading')

  const patch = (id, changes) =>
    setQueue(q => q.map(item => (item.id === id ? { ...item, ...changes } : item)))

  // Files are sent one after another; the backend processes each one in the background,
  // so the next upload can start as soon as the previous request returns.
  const onDrop = useCallback(async (accepted) => {
    if (!accepted.length) return
    const items = accepted.map(file => ({ id: ++idCounter.current, file }))
    setQueue(q => [
      ...q,
      ...items.map(({ id, file }) => ({
        id, name: file.name, size: file.size, type: extensionType(file.name),
        status: 'waiting', progress: 0,
      })),
    ])

    for (const { id, file } of items) {
      patch(id, { status: 'uploading' })
      try {
        const res = await upload({ file, onProgress: (pct) => patch(id, { progress: pct }) })
        patch(id, { status: 'done', progress: 100 })
        onSuccess?.(res.data.data)
      } catch (e) {
        patch(id, { status: 'error', error: e.response?.data?.message || e.message || 'Upload failed' })
      }
    }
  }, [upload, onSuccess])

  const { getRootProps, getInputProps, isDragActive, fileRejections } = useDropzone({
    onDrop,
    accept: ACCEPTED_FILE_TYPES,
    maxSize: MAX_BYTES,
    multiple: true,
    disabled: busy,
  })

  return (
    <Box>
      <Box {...getRootProps()} sx={{
        border: '2px dashed',
        borderColor: isDragActive ? 'primary.main' : 'divider',
        borderRadius: 3, p: 3.5, textAlign: 'center',
        cursor: busy ? 'not-allowed' : 'pointer',
        bgcolor: isDragActive ? '#F0EEFF' : 'background.paper',
        transition: 'all .2s ease',
        '&:hover': { borderColor: busy ? 'divider' : 'primary.main', bgcolor: busy ? 'background.paper' : '#F8F7FF' },
      }}>
        <input {...getInputProps()} />
        <CloudUpload sx={{ fontSize: 40, color: isDragActive ? 'primary.main' : 'text.disabled', mb: 1 }} />
        <Typography variant="h5" sx={{ mb: 0.5 }}>
          {isDragActive ? 'Drop your files here' : 'Drag & drop files'}
        </Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          or click to browse — several files at once, up to 50 MB each
        </Typography>
        <Button variant="outlined" size="small" disabled={busy}>Browse files</Button>
      </Box>

      {/* Supported formats */}
      <Box sx={{ mt: 2 }}>
        <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mb: 0.75 }}>
          Supported formats ({ACCEPTED_EXTENSIONS})
        </Typography>
        <Stack direction="row" spacing={0.75} flexWrap="wrap" useFlexGap>
          {['PDF', 'DOCX', 'TXT', 'MD', 'CSV', 'XLSX', 'XLS'].map(t => <FileTypeBadge key={t} fileType={t} />)}
        </Stack>
        <Typography variant="caption" color="text.disabled" sx={{ display: 'block', mt: 1 }}>
          Spreadsheets and CSV files are indexed row by row. Very large tables are indexed
          partially, and the document card tells you when that happens.
        </Typography>
      </Box>

      {/* Upload queue */}
      {queue.length > 0 && (
        <Box sx={{ mt: 2.5 }}>
          <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', mb: 0.5 }}>
            <Typography variant="h6" color="text.secondary">Uploads</Typography>
            {!busy && (
              <Button size="small" onClick={() => setQueue([])} sx={{ fontSize: '0.72rem' }}>Clear</Button>
            )}
          </Box>
          <Stack spacing={1}>
            {queue.map(item => (
              <Box key={item.id} sx={{ p: 1.25, border: '0.5px solid', borderColor: 'divider', borderRadius: 2 }}>
                <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                  {item.status === 'done' && <CheckCircle sx={{ fontSize: 18, color: 'success.main' }} />}
                  {item.status === 'error' && <ErrorOutline sx={{ fontSize: 18, color: 'error.main' }} />}
                  {item.status === 'waiting' && <HourglassEmpty sx={{ fontSize: 18, color: 'text.disabled' }} />}
                  {item.status === 'uploading' && <CloudUpload sx={{ fontSize: 18, color: 'primary.main' }} />}
                  <Box sx={{ flex: 1, minWidth: 0 }}>
                    <Typography variant="body2" noWrap fontWeight={500}>{item.name}</Typography>
                    <Typography variant="caption" color="text.secondary">
                      {formatFileSize(item.size)}
                      {item.status === 'done' && ' · uploaded — processing in the background'}
                      {item.status === 'waiting' && ' · waiting'}
                    </Typography>
                  </Box>
                  {item.type && <FileTypeBadge fileType={item.type} />}
                </Box>
                {item.status === 'uploading' && (
                  <LinearProgress variant="determinate" value={item.progress} sx={{ mt: 1 }} />
                )}
                {item.status === 'error' && (
                  <Typography variant="caption" color="error" sx={{ display: 'block', mt: 0.5 }}>
                    {item.error}
                  </Typography>
                )}
              </Box>
            ))}
          </Stack>
        </Box>
      )}

      {/* Files the dropzone refused (wrong type or too large) */}
      {fileRejections.length > 0 && (
        <Stack spacing={0.25} sx={{ mt: 1.5 }}>
          {fileRejections.map(({ file, errors }) => (
            <Typography key={file.name} variant="caption" color="error">
              {file.name}: {errors[0].code === 'file-invalid-type'
                ? `unsupported type — use ${ACCEPTED_EXTENSIONS}`
                : errors[0].message}
            </Typography>
          ))}
        </Stack>
      )}
    </Box>
  )
}
