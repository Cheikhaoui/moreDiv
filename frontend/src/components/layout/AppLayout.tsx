import { Link, NavLink, Outlet } from 'react-router'
import { cn } from '@/lib/utils'
import { ModelPicker } from '@/features/ai/ModelPicker'
import { Logo } from './Logo'

const links = [
  { to: '/portfolios', label: 'Portfolios' },
  { to: '/health', label: 'Health' },
]

// The shell shared by every page. <Outlet /> is where the matched child route renders.
export function AppLayout() {
  return (
    <div className="min-h-svh">
      <header className="border-b">
        <nav className="flex w-full items-center gap-6 px-4 py-3 sm:px-6 lg:px-8">
          <Link to="/" aria-label="moreDiv home">
            <Logo />
          </Link>
          {links.map((link) => (
            // NavLink = Angular's routerLink + routerLinkActive: className can be a function of isActive.
            <NavLink
              key={link.to}
              to={link.to}
              className={({ isActive }) =>
                cn('text-sm text-muted-foreground hover:text-foreground', isActive && 'font-medium text-foreground')
              }
            >
              {link.label}
            </NavLink>
          ))}
          <ModelPicker />
        </nav>
      </header>
      {/* Full width: tables of holdings and imports need the room. Forms keep their own narrow width. */}
      <main className="w-full px-4 py-8 sm:px-6 lg:px-8">
        <Outlet />
      </main>
    </div>
  )
}
