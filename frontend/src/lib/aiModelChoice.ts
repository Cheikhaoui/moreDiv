// The AI model option the user picked in the header, kept in the browser (localStorage) so it survives a
// reload. api/client.ts sends it with every request in the X-AI-Model header; null = the backend's default.
import { useSyncExternalStore } from 'react'

const KEY = 'moreDiv.aiModel'
const listeners = new Set<() => void>()

export function getAiModel(): string | null {
  try {
    return localStorage.getItem(KEY)
  } catch {
    return null // storage blocked (private mode): fall back to the default
  }
}

export function setAiModel(id: string | null) {
  try {
    if (id) localStorage.setItem(KEY, id)
    else localStorage.removeItem(KEY)
  } catch {
    // ignore: the choice just won't be remembered
  }
  listeners.forEach((l) => l())
}

/**
 * The stored choice as React state. useSyncExternalStore subscribes a component to a store outside React
 * (like an Angular service with a BehaviorSubject): every component using this re-renders when it changes.
 */
export function useAiModelChoice(): string | null {
  return useSyncExternalStore(
    (onChange) => {
      listeners.add(onChange)
      return () => listeners.delete(onChange)
    },
    getAiModel,
  )
}
