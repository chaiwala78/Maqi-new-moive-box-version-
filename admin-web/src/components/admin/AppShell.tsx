import { useEffect, useState, type ReactNode } from "react";
import { Link, useRouterState } from "@tanstack/react-router";
import {
  BarChart3,
  GalleryHorizontal,
  LayoutGrid,
  LayoutList,
  MoreHorizontal,
  Radio,
  Settings,
  Users,
  SlidersHorizontal,
  Bell,
  LogOut,
  ShieldCheck,
  Server,
  Search,
  ArrowLeft,
  Inbox,
  Wrench,
  Activity,
  Ban,
  Bug,
} from "lucide-react";
import { toast } from "sonner";
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetDescription } from "@/components/ui/sheet";
import { Button } from "@/components/ui/button";
import { changedKeys, discardDraft, loadAdmin, publishDraft, useAdmin } from "@/services/store";
import { adminService } from "@/services/admin-service";
import type { DataKey } from "@/services/types";
import { cn } from "@/lib/utils";
import { auth, logoutUser, isUserAdmin, loginWithGoogle } from "@/lib/firebase";
import { onAuthStateChanged, type User } from "firebase/auth";
import { AdminGatekeeper } from "./AdminGatekeeper";
import { useBackHandler } from "@/lib/useBackHandler";

const NAV_GROUPS = [
  {
    label: "Core",
    items: [
      { to: "/", label: "Overview", icon: LayoutGrid },
      { to: "/inbox", label: "Inbox", icon: Inbox },
      { to: "/overrides", label: "Overrides", icon: Wrench },
      { to: "/notifications", label: "Push", icon: Bell },
      { to: "/app-config", label: "App Config", icon: SlidersHorizontal },
    ],
  },
  {
    label: "Content",
    items: [
      { to: "/sections", label: "Sections", icon: LayoutList },
      { to: "/banners", label: "Banners", icon: GalleryHorizontal },
      { to: "/providers", label: "Providers", icon: Radio },
      { to: "/tools", label: "MovieBox & TG", icon: Search },
    ],
  },
  {
    label: "System",
    items: [
      { to: "/edge-control", label: "Edge", icon: Activity },
      { to: "/security", label: "Security", icon: Ban },
      { to: "/telemetry", label: "Errors", icon: Bug },
      { to: "/analytics", label: "Analytics", icon: BarChart3 },
      { to: "/users", label: "Users", icon: Users },
      { to: "/settings", label: "Systems", icon: Server },
    ],
  },
] as const;

const NAV = NAV_GROUPS.flatMap((g) => g.items);

export const PRIMARY_MOBILE_NAV = [
  { to: "/", label: "Home", icon: LayoutGrid },
  { to: "/inbox", label: "Inbox", icon: Inbox },
  { to: "/edge-control", label: "Edge", icon: Activity },
  { to: "/tools", label: "Tools", icon: Search },
] as const;

export const MORE_NAV = [
  { to: "/overrides", label: "Overrides", icon: Wrench },
  { to: "/security", label: "Security", icon: Ban },
  { to: "/telemetry", label: "Errors", icon: Bug },
  { to: "/notifications", label: "Push", icon: Bell },
  { to: "/app-config", label: "App Config", icon: SlidersHorizontal },
  { to: "/sections", label: "Sections", icon: LayoutList },
  { to: "/banners", label: "Banners", icon: GalleryHorizontal },
  { to: "/providers", label: "Providers", icon: Radio },
  { to: "/users", label: "Users", icon: Users },
  { to: "/analytics", label: "Analytics", icon: BarChart3 },
  { to: "/settings", label: "Systems", icon: Server },
] as const;

const KEY_LABEL: Record<DataKey, string> = {
  catalog: "Catalog",
  curated: "Curated collections",
  banners: "Hero banners",
  sections: "Home sections",
  providers: "Streaming providers",
  admins: "Admins",
};

export function AppShell({ children }: { children: ReactNode }) {
  const path = useRouterState({ select: (s) => s.location.pathname });
  const [more, setMore] = useState(false);
  const [currentUser, setCurrentUser] = useState<User | null>(auth.currentUser);
  const [isUnlocked, setIsUnlocked] = useState(false);
  const [needsClaim, setNeedsClaim] = useState(false);
  const [serverAdminEmail, setServerAdminEmail] = useState<string | null>(null);
  const [authChecking, setAuthChecking] = useState(true);

  // Mobile Back Button & Gesture Support for More Sheet
  useBackHandler(more, () => setMore(false), "mobile_more_sheet");

  useEffect(() => {
    let cancelled = false;

    // 1. Always verify HttpOnly server session cookie first (never trust localStorage/sessionStorage)
    async function verifySession() {
      try {
        try {
          sessionStorage.removeItem("maqi_admin_session");
          sessionStorage.removeItem("maqi_admin_verified");
          localStorage.removeItem("maqi_admin_session");
          localStorage.removeItem("maqi_custom_admin_pass");
        } catch {}

        const res = await fetch("/api/auth/session", { credentials: "include" });
        const data = (await res.json().catch(() => null)) as {
          authenticated?: boolean;
          email?: string | null;
          needsClaim?: boolean;
        } | null;

        if (!cancelled) {
          setIsUnlocked(Boolean(data?.authenticated));
          setServerAdminEmail(data?.email ?? null);
          setNeedsClaim(Boolean(data?.needsClaim));
          if (data?.authenticated) {
            void loadAdmin();
          }
        }
      } catch {
        if (!cancelled) setIsUnlocked(false);
      } finally {
        if (!cancelled) setAuthChecking(false);
      }
    }

    void verifySession();

    const unsub = onAuthStateChanged(auth, (u) => {
      if (u && !isUserAdmin(u.email)) {
        void logoutUser();
        setCurrentUser(null);
        return;
      }
      setCurrentUser(u);
    });

    return () => {
      cancelled = true;
      unsub();
    };
  }, []);

  async function handleLogout() {
    try {
      await fetch("/api/auth/logout", { method: "POST", credentials: "include" });
      await logoutUser();
    } catch {}
    setIsUnlocked(false);
    setServerAdminEmail(null);
    setCurrentUser(null);
    toast.success("Logged out successfully. Security gate locked.");
  }

  // COMPULSORY LOGIN SHIELD: If not unlocked via server session, render ONLY AdminGatekeeper
  if (authChecking) {
    return (
      <div className="min-h-screen w-full bg-background flex flex-col items-center justify-center text-foreground select-none">
        <div className="relative flex items-center justify-center">
          <div className="h-16 w-16 rounded-full border-2 border-primary/20 border-t-primary animate-spin" />
          <ShieldCheck className="h-7 w-7 text-primary absolute" />
        </div>
        <p className="mt-4 font-mono text-xs tracking-widest uppercase text-muted-foreground animate-pulse">
          Verifying Server Clearance...
        </p>
      </div>
    );
  }

  if (!isUnlocked) {
    return (
      <AdminGatekeeper
        needsClaim={needsClaim}
        onAuthenticated={(email) => {
          setServerAdminEmail(email || null);
          setNeedsClaim(false);
          setIsUnlocked(true);
          void loadAdmin();
        }}
      />
    );
  }

  const isActive = (to: string) => (to === "/" ? path === "/" : path.startsWith(to));

  const current = NAV.find((n) => isActive(n.to)) ?? NAV[0];

  return (
    <div className="min-h-screen md:pl-60 bg-background">
      {/* App header */}
      <header className="sticky top-0 z-30 border-b border-border bg-card/95 backdrop-blur">
        <div className="flex items-center gap-3 px-4 py-3 md:px-8">
          <span className="bg-brand flex h-10 w-10 shrink-0 items-center justify-center rounded-xl font-display text-lg font-bold text-primary-foreground shadow-sm md:hidden">
            M
          </span>
          <div className="min-w-0 flex-1 flex items-center gap-2.5">
            <h1 className="truncate text-lg font-semibold leading-tight">{current.label}</h1>
            <span className="hidden sm:inline-flex items-center gap-1 rounded-full bg-emerald-500/10 px-2 py-0.5 font-mono text-[10px] font-medium text-emerald-400">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              Live
            </span>
          </div>
          {!currentUser ? (
            <Button
              size="sm"
              variant="outline"
              onClick={async () => {
                try {
                  const u = await loginWithGoogle();
                  toast.success(`Firebase synced as ${u.email}`);
                } catch (e: any) {
                  toast.error(e?.message || "Google sign-in cancelled");
                }
              }}
              className="h-8 gap-1.5 rounded-xl border-amber-500/40 bg-amber-500/10 text-amber-300 hover:bg-amber-500/20 text-[11px] font-semibold cursor-pointer"
            >
              <ShieldCheck className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Connect Google Auth</span>
              <span className="sm:hidden">Google Sync</span>
            </Button>
          ) : (
            <span className="hidden sm:inline-flex items-center gap-1.5 rounded-xl border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-1 text-[11px] font-medium text-emerald-300">
              <ShieldCheck className="h-3.5 w-3.5" />
              {currentUser.email?.split("@")[0]}
            </span>
          )}
          <Link
            to="/settings"
            aria-label="Settings"
            className="flex h-10 w-10 items-center justify-center rounded-xl text-muted-foreground hover:bg-secondary hover:text-foreground"
          >
            <Settings className="h-5 w-5" />
          </Link>
          <button
            onClick={handleLogout}
            aria-label={`Log out ${currentUser?.email ?? ""}`}
            className="flex h-10 w-10 items-center justify-center rounded-xl text-muted-foreground hover:bg-secondary hover:text-destructive"
          >
            <LogOut className="h-5 w-5" />
          </button>
        </div>
      </header>

      {/* Desktop / tablet rail */}
      <aside className="fixed inset-y-0 left-0 z-40 hidden w-60 flex-col justify-between border-r border-border bg-sidebar md:flex">
        <div className="flex min-h-0 flex-1 flex-col overflow-y-auto">
          <div className="flex items-center gap-2.5 px-5 py-4">
            <span className="bg-brand flex h-8 w-8 items-center justify-center rounded-lg font-display text-sm font-bold text-primary-foreground">
              M
            </span>
            <span className="font-display text-base font-bold">MaQi</span>
          </div>
          <nav className="flex flex-col gap-4 px-3 pb-4">
            {NAV_GROUPS.map((group) => (
              <div key={group.label} className="space-y-0.5">
                <p className="px-3 pb-1 font-mono text-[10px] font-medium uppercase tracking-wider text-muted-foreground/70">
                  {group.label}
                </p>
                {group.items.map((n) => (
                  <Link
                    key={n.to}
                    to={n.to}
                    className={cn(
                      "flex items-center gap-2.5 rounded-lg px-3 py-2 text-[13px] font-medium text-muted-foreground transition-colors hover:bg-secondary hover:text-foreground",
                      isActive(n.to) && "bg-brand text-primary-foreground hover:bg-brand hover:text-primary-foreground"
                    )}
                  >
                    <n.icon className="h-4 w-4 shrink-0" /> {n.label}
                  </Link>
                ))}
              </div>
            ))}
          </nav>
        </div>

        <div className="border-t border-border p-3">
          <p className="truncate px-3 pb-2 text-xs text-muted-foreground">{currentUser?.email || "admin"}</p>
          <button
            onClick={handleLogout}
            className="flex w-full items-center gap-2 rounded-xl px-3 py-2 text-sm font-medium text-destructive hover:bg-destructive/10"
          >
            <LogOut className="h-4 w-4" /> Sign out
          </button>
        </div>
      </aside>

      <main className="mx-auto max-w-5xl px-4 pb-44 pt-5 md:px-8 md:pb-24 md:pt-8">{children}</main>

      <PublishBar />

      {/* Mobile bottom dock (Native Web App Feel) */}
      <nav className="bg-[#0B0E14]/95 backdrop-blur-2xl fixed inset-x-0 bottom-0 z-40 grid grid-cols-5 gap-1 px-2 pt-2 pb-[calc(0.5rem+env(safe-area-inset-bottom))] md:hidden border-t border-white/10 shadow-2xl">
        {PRIMARY_MOBILE_NAV.map((n) => (
          <Link
            key={n.to}
            to={n.to}
            className={cn(
              "flex flex-col items-center gap-1 rounded-xl py-2 text-[10px] font-medium transition active:scale-95",
              isActive(n.to)
                ? "bg-primary text-white font-bold shadow-md shadow-red-900/40"
                : "text-muted-foreground hover:text-foreground"
            )}
          >
            <n.icon className="h-5 w-5" />
            <span className="max-w-full truncate px-0.5">{n.label}</span>
          </Link>
        ))}
        <button
          onClick={() => setMore(true)}
          className={cn(
            "flex flex-col items-center gap-1 rounded-xl py-2 text-[10px] font-medium transition active:scale-95 cursor-pointer",
            MORE_NAV.some((n) => isActive(n.to))
              ? "bg-primary text-white font-bold shadow-md shadow-red-900/40"
              : "text-muted-foreground hover:text-foreground"
          )}
        >
          <MoreHorizontal className="h-5 w-5" /> More
        </button>
      </nav>

      {/* Mobile More Sheet */}
      <Sheet open={more} onOpenChange={setMore}>
        <SheetContent side="bottom" className="glass rounded-t-3xl border border-white/10 p-5 max-h-[85vh] overflow-y-auto">
          <SheetHeader className="text-left pb-3 border-b border-border/40">
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setMore(false)}
                aria-label="Back"
                className="flex h-9 w-9 items-center justify-center rounded-xl bg-white/5 hover:bg-white/10 text-neutral-200 border border-white/10 transition active:scale-95 cursor-pointer mr-1"
              >
                <ArrowLeft className="h-4 w-4" />
              </button>
              <div>
                <SheetTitle className="text-base font-bold text-foreground">Menu</SheetTitle>
                <SheetDescription className="sr-only">Navigation links</SheetDescription>
              </div>
            </div>
          </SheetHeader>
          <div className="flex flex-col gap-1.5 pt-3 pb-8">
            {MORE_NAV.map((n) => (
              <Link
                key={n.to}
                to={n.to}
                onClick={() => setMore(false)}
                className={cn(
                  "flex items-center gap-3 rounded-xl px-3.5 py-3 text-xs font-semibold transition active:scale-98",
                  isActive(n.to)
                    ? "bg-primary text-white shadow-md shadow-red-900/30"
                    : "text-neutral-300 hover:bg-white/5 hover:text-white bg-neutral-900/40 border border-white/5"
                )}
              >
                <n.icon className="h-4 w-4 text-primary" /> {n.label}
              </Link>
            ))}
            <div className="pt-3 mt-2 border-t border-border/40">
              <button
                onClick={() => {
                  setMore(false);
                  handleLogout();
                }}
                className="w-full flex items-center justify-center gap-2 rounded-xl px-3 py-3 text-xs text-red-400 hover:bg-red-500/10 transition font-bold border border-red-500/20 active:scale-98 cursor-pointer"
              >
                <LogOut className="h-4 w-4" /> Sign out
              </button>
            </div>
          </div>
        </SheetContent>
      </Sheet>
    </div>
  );
}

function PublishBar() {
  const s = useAdmin();
  const keys = changedKeys(s);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  if (!keys.length) return null;

  async function confirm() {
    setBusy(true);
    try {
      const res = await publishDraft();
      if (res.status === "confirmed") toast.success("Published — confirmed by backend");
      else if (res.status === "demo")
        toast.warning("Demo — nothing was sent to production", {
          description: "Draft saved locally as the new demo baseline.",
        });
      else toast.error("Publish failed", { description: res.message });
      if (res.status !== "error") setOpen(false);
    } catch {
      toast.error("Publish failed", { description: "No response from backend. Nothing was changed." });
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <div className="glass fixed inset-x-3 bottom-[calc(5rem+env(safe-area-inset-bottom))] z-30 rounded-full border-primary/30 py-1.5 pl-4 pr-1.5 shadow-lg md:inset-x-auto md:bottom-4 md:left-[calc(14rem+1rem)] md:right-4">
        <div className="mx-auto flex max-w-5xl items-center justify-between gap-3">
          <p className="min-w-0 truncate text-xs text-muted-foreground">
            <span className="text-foreground">{keys.length}</span> unpublished
            <span className="hidden sm:inline"> area{keys.length > 1 ? "s" : ""}</span>
          </p>
          <div className="flex shrink-0 gap-1">
            <Button
              size="sm"
              variant="ghost"
              className="rounded-full"
              onClick={() => {
                discardDraft();
                toast("Draft discarded");
              }}
            >
              Discard
            </Button>
            <Button size="sm" className="rounded-full" onClick={() => setOpen(true)}>
              Review & Publish
            </Button>
          </div>
        </div>
      </div>
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent side="bottom" className="glass mx-auto max-w-lg rounded-t-2xl">
          <SheetHeader>
            <SheetTitle>Review Changes</SheetTitle>
            <SheetDescription>The following areas have unsaved draft modifications:</SheetDescription>
          </SheetHeader>
          <div className="space-y-4 px-4 pb-6 pt-3">
            <ul className="divide-y divide-border rounded-xl border border-border">
              {keys.map((k) => (
                <li key={k} className="flex items-center justify-between px-3 py-2 text-sm">
                  <span>{KEY_LABEL[k]}</span>
                  <span className="font-mono text-xs text-primary">MODIFIED</span>
                </li>
              ))}
            </ul>
            <div className="flex gap-2">
              <Button variant="secondary" className="flex-1" onClick={() => setOpen(false)}>
                Continue Editing
              </Button>
              <Button className="flex-1" disabled={busy} onClick={confirm}>
                {busy ? "Publishing..." : "Confirm & Publish"}
              </Button>
            </div>
          </div>
        </SheetContent>
      </Sheet>
    </>
  );
}
