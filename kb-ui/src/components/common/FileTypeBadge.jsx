import { Chip } from '@mui/material'
import { getFileTypeMeta } from '../../utils'

export default function FileTypeBadge({ fileType }) {
  if (!fileType) return null
  const meta = getFileTypeMeta(fileType)
  return (
    <Chip
      label={meta.label}
      size="small"
      sx={{ height: 18, fontSize: '0.65rem', fontWeight: 600, color: meta.color, bgcolor: meta.bg }}
    />
  )
}
