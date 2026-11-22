import { Link, NavLink, Outlet } from 'react-router'
import { cn } from '@/lib/utils'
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
        <nav className="mx-auto flex max-w-4xl items-center gap-6 px-4 py-3">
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
        </nav>
      </header>
      <main className="mx-auto max-w-4xl px-4 py-8">
        <Outlet />
      </main>
    </div>
  )
}
