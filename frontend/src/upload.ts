import { request } from './api/http'
import type { DocumentResp, UploadInitResp } from './api/types'

const CHUNK_SIZE = 5 * 1024 * 1024

async function sha256Hex(data: ArrayBuffer): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', data)
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('')
}

export async function uploadBidDocument(
  projectId: number,
  file: File,
  onProgress?: (done: number, total: number) => void
): Promise<DocumentResp> {
  if (file.size <= 0) throw new Error('文件是空的，换一份再上传')
  const hash = await sha256Hex(await file.arrayBuffer())
  const totalChunks = Math.max(1, Math.ceil(file.size / CHUNK_SIZE))
  const init = await request<UploadInitResp>(`/api/projects/${projectId}/documents/init`, {
    method: 'POST',
    body: { fileName: file.name, fileSize: file.size, fileHash: hash, totalChunks },
  })
  if (init.instant) {
    onProgress?.(totalChunks, totalChunks)
  } else {
    const uploaded = new Set(init.uploadedChunks || [])
    let done = uploaded.size
    onProgress?.(done, totalChunks)
    for (let i = 0; i < totalChunks; i++) {
      if (uploaded.has(i)) continue
      const blob = file.slice(i * CHUNK_SIZE, Math.min(file.size, (i + 1) * CHUNK_SIZE))
      const fd = new FormData()
      fd.append('uploadId', init.uploadId)
      fd.append('chunkIndex', String(i))
      fd.append('file', blob, file.name)
      await request<unknown>(`/api/projects/${projectId}/documents/upload`, { method: 'POST', body: fd })
      done += 1
      onProgress?.(done, totalChunks)
    }
  }
  return request<DocumentResp>(`/api/projects/${projectId}/documents/complete`, {
    method: 'POST',
    body: { uploadId: init.uploadId },
  })
}
