import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { Bot, Send, User } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import { cn } from '@/lib/utils'
import { useAsk, useClearChat, type ChatMessage, type ChatScope } from './advisorApi'
import { Markdown } from './Markdown'

/** Shared by the portfolio assistant and the overall one: only the scope and suggestions differ. */
export function ClearChatButton({ scope, description }: { scope: ChatScope; description: string }) {
  const clear = useClearChat(scope)
  return (
    <ConfirmDeleteButton
      title="Clear the chat?"
      description={description}
      onConfirm={() => clear.mutateAsync()}
    />
  )
}

export function Chat({ scope, messages, disabled, suggestions, waitingText }: {
  scope: ChatScope
  messages: ChatMessage[]
  disabled: boolean
  suggestions: string[]
  waitingText: string
}) {
  const [draft, setDraft] = useState('')
  const ask = useAsk(scope)
  const error = ask.error?.message // every failure here is one message (no form fields to attach it to)

  // useRef holds a DOM element across renders without causing re-renders (like Angular's @ViewChild).
  // useEffect runs after React has updated the page: here, scroll to the newest message.
  const bottom = useRef<HTMLDivElement>(null)
  useEffect(() => {
    bottom.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [messages.length, ask.isPending])

  function send(text: string) {
    const question = text.trim()
    if (!question || ask.isPending) return
    // The draft is cleared only on success, so a failed question can be sent again without retyping.
    ask.mutate(question, { onSuccess: () => setDraft('') })
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    send(draft)
  }

  // Enter sends, Shift+Enter adds a new line (as in most chat apps).
  function handleKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      send(draft)
    }
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="flex max-h-[min(70vh,720px)] flex-col gap-3 overflow-y-auto pr-1">
        {messages.length === 0 && !ask.isPending && (
          <div className="flex flex-wrap gap-2">
            {suggestions.map((s) => (
              <Button key={s} variant="outline" size="sm" disabled={disabled} onClick={() => send(s)}>{s}</Button>
            ))}
          </div>
        )}
        {messages.map((m) => <Bubble key={m.id} role={m.role} content={m.content} />)}
        {/* While waiting, show the question already (ask.variables is what was passed to mutate). */}
        {ask.isPending && (
          <>
            <Bubble role="USER" content={ask.variables} />
            <p className="flex items-center gap-2 pl-9 text-sm text-muted-foreground">
              <span className="size-2 animate-pulse rounded-full bg-primary" />
              {waitingText}
            </p>
          </>
        )}
        <div ref={bottom} />
      </div>

      {error && <p className="text-sm text-destructive">{error}</p>}
      <form onSubmit={handleSubmit} className="flex items-end gap-2">
        <Textarea
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          onKeyDown={handleKeyDown}
          placeholder="Ask about your portfolio, a stock, what to buy next…"
          rows={2}
          maxLength={4000}
          disabled={disabled}
          className="min-h-0 resize-none"
          aria-label="Your question"
        />
        <Button type="submit" size="icon" disabled={disabled || ask.isPending || !draft.trim()} aria-label="Send">
          <Send />
        </Button>
      </form>
      <p className="text-xs text-muted-foreground">
        AI answers based on your goals, live Yahoo Finance data and web searches for recent news (sources are listed
        under the answer). Portfolio numbers are calculated by the app, not the AI. Not personal financial advice.
        Each question uses your Anthropic API credits; web searches are billed extra.
      </p>
    </div>
  )
}

function Bubble({ role, content }: { role: ChatMessage['role']; content: string }) {
  const user = role === 'USER'
  return (
    <div className={cn('flex gap-2', user && 'flex-row-reverse')}>
      <div className={cn('mt-1 flex size-7 shrink-0 items-center justify-center rounded-full',
        user ? 'bg-primary text-primary-foreground' : 'bg-muted')}>
        {user ? <User className="size-4" /> : <Bot className="size-4" />}
      </div>
      <div className={cn('max-w-[min(100%,52rem)] rounded-lg px-3 py-2 text-sm',
        user ? 'bg-primary text-primary-foreground whitespace-pre-wrap' : 'bg-muted/60')}>
        {user ? content : <Markdown>{content}</Markdown>}
      </div>
    </div>
  )
}
