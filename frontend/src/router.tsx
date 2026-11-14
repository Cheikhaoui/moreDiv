import { createBrowserRouter, Navigate } from 'react-router'
import { AppLayout } from '@/components/layout/AppLayout'
import { RouteError } from '@/components/layout/RouteError'
import { HealthPage } from '@/features/health/HealthPage'
import { EditPortfolioPage } from '@/features/portfolios/EditPortfolioPage'
import { NewPortfolioPage } from '@/features/portfolios/NewPortfolioPage'
import { PortfolioDetailPage } from '@/features/portfolios/PortfolioDetailPage'
import { PortfoliosPage } from '@/features/portfolios/PortfoliosPage'

// Like Angular's `Routes` array: a tree of URL segments -> components.
// `children` render inside the parent's <Outlet /> (Angular: <router-outlet>).
// We only use the router for navigation; server data stays in TanStack Query, so no route loaders.
export const router = createBrowserRouter([
  {
    path: '/',
    element: <AppLayout />,
    errorElement: <RouteError />,
    children: [
      { index: true, element: <Navigate to="/portfolios" replace /> },
      { path: 'portfolios', element: <PortfoliosPage /> },
      { path: 'portfolios/new', element: <NewPortfolioPage /> },
      { path: 'portfolios/:id', element: <PortfolioDetailPage /> },
      { path: 'portfolios/:id/edit', element: <EditPortfolioPage /> },
      { path: 'health', element: <HealthPage /> },
    ],
  },
])
