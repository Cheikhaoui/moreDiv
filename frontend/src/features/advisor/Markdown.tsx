import ReactMarkdown, { type Components } from 'react-markdown'
import remarkGfm from 'remark-gfm'

// The assistant answers in Markdown. react-markdown turns it into React elements (no raw HTML, so
// nothing in an answer can inject scripts); `components` gives each element our Tailwind styling.
const components: Components = {
  p: (props) => <p className="my-2 first:mt-0 last:mb-0" {...props} />,
  ul: (props) => <ul className="my-2 list-disc pl-5" {...props} />,
  ol: (props) => <ol className="my-2 list-decimal pl-5" {...props} />,
  li: (props) => <li className="my-0.5" {...props} />,
  h1: (props) => <h3 className="mt-3 mb-1 font-semibold" {...props} />,
  h2: (props) => <h3 className="mt-3 mb-1 font-semibold" {...props} />,
  h3: (props) => <h4 className="mt-3 mb-1 font-semibold" {...props} />,
  strong: (props) => <strong className="font-semibold" {...props} />,
  a: (props) => <a className="text-primary underline underline-offset-4" target="_blank" rel="noreferrer" {...props} />,
  code: (props) => <code className="rounded bg-muted px-1 py-0.5 text-[0.85em]" {...props} />,
  table: (props) => (
    <div className="my-2 overflow-x-auto">
      <table className="w-full border-collapse text-sm tabular-nums" {...props} />
    </div>
  ),
  th: (props) => <th className="border-b px-2 py-1 text-left font-medium" {...props} />,
  td: (props) => <td className="border-b px-2 py-1" {...props} />,
}

export function Markdown({ children }: { children: string }) {
  return <ReactMarkdown remarkPlugins={[remarkGfm]} components={components}>{children}</ReactMarkdown>
}
