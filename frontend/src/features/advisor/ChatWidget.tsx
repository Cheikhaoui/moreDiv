import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent, type ReactNode } from 'react'
import { ArrowUp, History, Maximize2, MessageCircle, Minimize2, Minus, SquarePen, Trash2 } from 'lucide-react'
import { ConfirmDeleteButton } from '@/components/common/ConfirmDeleteButton'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import { formatDate } from '@/lib/format'
import { cn } from '@/lib/utils'
import { useAsk, useDeleteSession, useSession, type ChatScope, type Session } from './advisorApi'
import { Markdown } from './Markdown'

type Props = {
  scope: ChatScope
  /** e.g. "Portfolio assistant"; shown under the chat's title */
  name: string
  sessions: Session[]
  available: boolean
  suggestions: string[]
  waitingText: string
  /** One short line about what the assistant knows, e.g. "Uses your 2 goals". */
  context: ReactNode
  /** Why a new chat can't be started yet (e.g. no goals), or null. */
  blocked?: string | null
}

/**
 * A chat window in the bottom-right corner, like a support chat: closed it is a small button, open it
 * floats over the page. It holds several chats (sessions): "New chat" starts an empty one, the history
 * button lists the earlier ones. Shared by the portfolio assistant and the overall one.
 */
export function ChatWidget({ scope, name, sessions, available, suggestions, waitingText, context, blocked }: Props) {
  // Component state (useState) is like a field of an Angular component: changing it re-renders.
  const [open, setOpen] = useState(false)
  const [wide, setWide] = useState(false)
  const [showList, setShowList] = useState(false)
  // Lazy initial value: open the most recent chat, so earlier work is right there. null = a new chat.
  const [sessionId, setSessionId] = useState<number | null>(() => sessions[0]?.id ?? null)

  const ask = useAsk(scope)
  const current = sessions.find((s) => s.id === sessionId)

  function openSession(id: number | null) {
    if (!ask.isPending) ask.reset() // forget the error of another chat
    setSessionId(id)
    setShowList(false)
  }

  if (!open) {
    return (
      <Button onClick={() => setOpen(true)} className="fixed right-4 bottom-4 z-40 h-11 rounded-full px-4 shadow-lg">
        <MessageCircle /> Ask the assistant
        {ask.isPending && <span className="size-2 animate-pulse rounded-full bg-primary-foreground" />}
      </Button>
    )
  }

  return (
    <div
      role="dialog"
      aria-label={name}
      className={cn(
        'fixed right-4 bottom-4 z-40 flex flex-col overflow-hidden rounded-xl border bg-background shadow-2xl',
        wide
          ? 'h-[calc(100dvh-2rem)] w-[min(760px,calc(100vw-2rem))]'
          : 'h-[min(640px,calc(100dvh-2rem))] w-[min(420px,calc(100vw-2rem))]',
      )}
    >
      <header className="flex items-center gap-1 border-b px-2 py-1.5">
        <IconButton label={showList ? 'Back to the chat' : 'Earlier chats'} active={showList}
          onClick={() => setShowList((v) => !v)}>
          <History />
        </IconButton>
        <div className="min-w-0 flex-1 px-1">
          <p className="truncate text-sm font-medium">{showList ? 'Your chats' : current?.title ?? 'New chat'}</p>
          <p className="truncate text-xs text-muted-foreground">{name}</p>
        </div>
        <IconButton label="New chat" onClick={() => openSession(null)}><SquarePen /></IconButton>
        <IconButton label={wide ? 'Smaller' : 'Larger'} onClick={() => setWide((v) => !v)} className="max-sm:hidden">
          {wide ? <Minimize2 /> : <Maximize2 />}
        </IconButton>
        <IconButton label="Minimize" onClick={() => setOpen(false)}><Minus /></IconButton>
      </header>

      <div className="border-b bg-muted/40 px-3 py-1.5 text-xs text-muted-foreground">{context}</div>

      {showList ? (
        <SessionList scope={scope} sessions={sessions} currentId={sessionId} onOpen={openSession} />
      ) : (
        <Conversation key={sessionId ?? 'new'} sessionId={sessionId} ask={ask} available={available}
          suggestions={suggestions} waitingText={waitingText} blocked={sessionId === null ? blocked : null}
          onStarted={(id) => setSessionId((cur) => (cur === null ? id : cur))} />
      )}
    </div>
  )
}

/**
 * The messages of one chat and the box to type in. `key` on <Conversation> above gives each chat its own
 * instance: switching chats throws the old one away (draft and scroll included), like a fresh component.
 */
function Conversation({ sessionId, ask, available, suggestions, waitingText, blocked, onStarted }: {
  sessionId: number | null
  ask: ReturnType<typeof useAsk>
  available: boolean
  suggestions: string[]
  waitingText: string
  blocked?: string | null
  onStarted: (sessionId: number) => void
}) {
  const [draft, setDraft] = useState('')
  const { data, isPending, isError, error } = useSession(sessionId)
  const messages = data?.messages ?? []
  // The one question in flight may belong to another chat: show it only in its own.
  const waiting = ask.isPending && ask.variables.sessionId === sessionId
  const askError = !ask.isPending && ask.variables?.sessionId === sessionId ? ask.error?.message : undefined
  const disabled = !available || !!blocked

  // useRef keeps a DOM element across renders (like @ViewChild); useEffect runs after the page updated.
  const bottom = useRef<HTMLDivElement>(null)
  useEffect(() => {
    bottom.current?.scrollIntoView({ block: 'end' })
  }, [messages.length, waiting])

  function send(text: string) {
    const content = text.trim()
    if (!content || ask.isPending || disabled) return
    // The draft is cleared only on success, so a failed question can be sent again without retyping.
    ask.mutate({ sessionId, content }, {
      onSuccess: (saved) => {
        setDraft('')
        if (sessionId === null) onStarted(saved.session.id)
      },
    })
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
    <>
      <div className="flex flex-1 flex-col gap-3 overflow-y-auto px-3 py-3">
        {sessionId !== null && isPending && <p className="text-sm text-muted-foreground">Loading…</p>}
        {isError && <p className="text-sm text-destructive">Could not load this chat: {error.message}</p>}
        {sessionId === null && !waiting && (
          <div className="my-auto flex flex-col items-center gap-3 text-center">
            <MessageCircle className="size-8 text-muted-foreground" />
            <p className="text-sm text-muted-foreground">
              {blocked ?? 'Ask anything about your investments. Your goals are always taken into account.'}
            </p>
            <div className="flex flex-col items-stretch gap-1.5">
              {suggestions.map((s) => (
                <Button key={s} variant="outline" size="sm" disabled={disabled}
                  className="h-auto justify-start py-1.5 text-left whitespace-normal" onClick={() => send(s)}>
                  {s}
                </Button>
              ))}
            </div>
          </div>
        )}
        {messages.map((m) => <Bubble key={m.id} user={m.role === 'USER'} content={m.content} model={m.model} />)}
        {/* While waiting, show the question already (ask.variables is what was passed to mutate). */}
        {waiting && (
          <>
            <Bubble user content={ask.variables.content} />
            <div className="flex items-center gap-2 text-xs text-muted-foreground">
              <span className="flex gap-1 rounded-2xl bg-muted px-3 py-2.5">
                {[0, 150, 300].map((delay) => (
                  <span key={delay} className="size-1.5 animate-bounce rounded-full bg-muted-foreground"
                    style={{ animationDelay: `${delay}ms` }} />
                ))}
              </span>
              {waitingText}
            </div>
          </>
        )}
        <div ref={bottom} />
      </div>

      <div className="border-t p-2">
        {askError && <p className="px-1 pb-1.5 text-xs text-destructive">{askError}</p>}
        {!available && (
          <p className="px-1 pb-1.5 text-xs text-amber-700 dark:text-amber-400">
            The assistant is not set up: put ANTHROPIC_API_KEY in backend/.env and restart the backend.
          </p>
        )}
        <form onSubmit={handleSubmit}
          className="flex items-end gap-2 rounded-lg border bg-background p-1.5 focus-within:ring-2 focus-within:ring-ring/40">
          <Textarea
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={handleKeyDown}
            placeholder={sessionId === null ? 'Ask a question…' : 'Reply…'}
            rows={1}
            maxLength={4000}
            disabled={disabled}
            autoFocus
            className="max-h-36 min-h-9 resize-none border-0 px-1.5 py-1.5 shadow-none focus-visible:ring-0"
            aria-label="Your question"
          />
          <Button type="submit" size="icon" className="size-8 shrink-0 rounded-full"
            disabled={disabled || ask.isPending || !draft.trim()} aria-label="Send">
            <ArrowUp />
          </Button>
        </form>
        <p className="px-1 pt-1.5 text-[11px] leading-tight text-muted-foreground"
          title="Answers use your goals, live Yahoo Finance data and web searches for recent news (sources are listed under the answer). Portfolio numbers are calculated by the app, not the AI. Each question uses your Anthropic API credits; web searches are billed extra.">
          AI answers, not personal financial advice. Numbers come from the app. Uses API credits.
        </p>
      </div>
    </>
  )
}

function SessionList({ scope, sessions, currentId, onOpen }: {
  scope: ChatScope
  sessions: Session[]
  currentId: number | null
  onOpen: (id: number | null) => void
}) {
  const remove = useDeleteSession(scope)
  return (
    <div className="flex flex-1 flex-col gap-1 overflow-y-auto p-2">
      <Button variant="outline" size="sm" className="mb-1 justify-start" onClick={() => onOpen(null)}>
        <SquarePen /> New chat
      </Button>
      {sessions.length === 0 && <p className="p-2 text-sm text-muted-foreground">No chats yet.</p>}
      {sessions.map((s) => (
        <div key={s.id}
          className={cn('group flex items-center rounded-md hover:bg-muted', s.id === currentId && 'bg-muted')}>
          <button type="button" onClick={() => onOpen(s.id)} className="min-w-0 flex-1 px-2 py-1.5 text-left">
            <p className="truncate text-sm">{s.title}</p>
            <p className="text-xs text-muted-foreground">{formatDate(s.updatedAt.slice(0, 10))}</p>
          </button>
          <ConfirmDeleteButton
            title="Delete this chat?"
            description={`“${s.title}” and all its messages are deleted. Your goals are kept.`}
            onConfirm={async () => {
              await remove.mutateAsync(s.id)
              if (s.id === currentId) onOpen(null)
            }}
            trigger={
              <Button variant="ghost" size="icon" aria-label="Delete chat"
                className="size-8 text-muted-foreground opacity-0 group-hover:opacity-100 focus-visible:opacity-100">
                <Trash2 />
              </Button>
            }
          />
        </div>
      ))}
    </div>
  )
}

function Bubble({ user, content, model }: { user: boolean; content: string; model?: string | null }) {
  return user ? (
    <div className="ml-auto max-w-[85%] rounded-2xl rounded-br-sm bg-primary px-3 py-2 text-sm whitespace-pre-wrap text-primary-foreground">
      {content}
    </div>
  ) : (
    <div className="max-w-full rounded-2xl rounded-bl-sm bg-muted px-3 py-2 text-sm">
      <Markdown>{content}</Markdown>
      {model && <p className="mt-1 text-xs text-muted-foreground">{model}</p>}
    </div>
  )
}

function IconButton({ label, onClick, active, className, children }: {
  label: string
  onClick: () => void
  active?: boolean
  className?: string
  children: ReactNode
}) {
  return (
    <Button variant="ghost" size="icon" title={label} aria-label={label} onClick={onClick}
      className={cn('size-8 text-muted-foreground', active && 'bg-muted text-foreground', className)}>
      {children}
    </Button>
  )
}
