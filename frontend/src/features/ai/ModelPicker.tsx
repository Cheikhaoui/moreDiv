import { useEffect } from 'react'
import { Sparkles } from 'lucide-react'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { setAiModel, useAiModelChoice } from '@/lib/aiModelChoice'
import { useAiModels } from './aiApi'

/** The AI model for chats, buy plans and imports, in the app header. Remembered in this browser. */
export function ModelPicker() {
  const { data: options } = useAiModels()
  const stored = useAiModelChoice()
  const fallback = options?.find((o) => o.isDefault)?.id ?? ''
  const known = options?.some((o) => o.id === stored)

  // A choice the backend no longer offers would be rejected: forget it and use the default.
  useEffect(() => {
    if (options && stored && !known) setAiModel(null)
  }, [options, stored, known])

  if (!options) return null
  const current = options.find((o) => o.id === (known ? stored : fallback))

  return (
    <label className="ml-auto flex items-center gap-2 text-sm text-muted-foreground" title={current?.description}>
      <Sparkles className="size-4" aria-hidden="true" />
      <span className="hidden sm:inline">AI model</span>
      <NativeSelect
        size="sm"
        value={current?.id ?? ''}
        onChange={(e) => setAiModel(e.target.value === fallback ? null : e.target.value)}
        aria-label="AI model"
      >
        {options.map((o) => (
          <NativeSelectOption key={o.id} value={o.id}>
            {o.label}: {o.model} (${o.inputPricePerMillion} / ${o.outputPricePerMillion} per M tokens)
          </NativeSelectOption>
        ))}
      </NativeSelect>
    </label>
  )
}
