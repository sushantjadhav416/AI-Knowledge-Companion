import { useState, useCallback, useRef } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import chatService from '../api/chatService'
import toast from 'react-hot-toast'

export function useSessions() {
  return useQuery({
    queryKey: ['chat-sessions'],
    queryFn: async () => (await chatService.getSessions()).data.data ?? [],
    staleTime: 30_000,
  })
}

export function useSessionHistory(sessionId) {
  return useQuery({
    queryKey: ['chat-history', sessionId],
    queryFn: async () => (await chatService.getHistory(sessionId)).data.data ?? [],
    enabled: !!sessionId,
  })
}

export function useCreateSession() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ documentId, title }) => chatService.createSession(documentId, title),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['chat-sessions'] }),
  })
}

export function useDeleteSession() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (sessionId) => chatService.deleteSession(sessionId),
    onSuccess: () => {
      toast.success('Session deleted')
      queryClient.invalidateQueries({ queryKey: ['chat-sessions'] })
    },
  })
}

export function useSendMessage() {
  return useMutation({ mutationFn: (payload) => chatService.chat(payload) })
}

/**
 * Streaming chat. startStream(payload, onComplete) calls onComplete(fullAnswer, sources)
 * once the answer has finished, where sources are the citations sent after the last token.
 */
export function useStreamingChat() {
  const [streamingText, setStreamingText] = useState('')
  const [isStreaming, setIsStreaming] = useState(false)
  const [sources, setSources] = useState([])
  const abortRef = useRef(null)

  const startStream = useCallback((payload, onComplete) => {
    setStreamingText('')
    setSources([])
    setIsStreaming(true)

    let answer = ''
    let citations = []

    abortRef.current = chatService.chatStream(payload, {
      onToken: (token) => {
        answer += token
        setStreamingText(answer)
      },
      onSources: (list) => {
        citations = Array.isArray(list) ? list : []
        setSources(citations)
      },
      onDone: () => {
        setIsStreaming(false)
        onComplete?.(answer, citations)
      },
      onError: (err) => {
        setIsStreaming(false)
        toast.error('Streaming failed: ' + err.message)
      },
    })
  }, [])

  const cancelStream = useCallback(() => {
    abortRef.current?.()
    setIsStreaming(false)
  }, [])

  return { streamingText, isStreaming, sources, startStream, cancelStream }
}
