import { useEffect, useState } from "react";
import { createFileRoute } from "@tanstack/react-router";
import {
  Search,
  RefreshCw,
  Plus,
  MoreVertical,
  Copy,
  Check,
  Mail,
  KeyRound,
  Trash2,
  Ban,
  CheckCircle2,
  ShieldCheck,
  ChevronLeft,
  ChevronRight,
  UserPlus,
  ArrowUpDown,
  ArrowDown,
  ArrowUp,
  X,
  ExternalLink,
  Smartphone,
  UserX,
  UserCheck,
  Users,
  Cpu,
} from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { pageHead } from "@/lib/head";
import {
  auth,
  fetchRegisteredUsers,
  fetchDeviceTelemetryStats,
  deleteUserFromDatabase,
  toggleUserAccountDisabled,
  sendUserPasswordReset,
  createNewUserInDatabase,
  loginWithGoogle,
  onAuthStateChanged,
  type DeviceTelemetryStats,
  type RegisteredAppUser,
  ADMIN_EMAILS,
  ADMIN_OWNER_EMAIL,
} from "@/lib/firebase";
import { AdminAuthModal } from "@/components/admin/AdminAuthModal";
import type { User } from "firebase/auth";

export const Route = createFileRoute("/users")({
  head: pageHead(
    "Authentication Users",
    "Firebase Authentication console: user identifiers, auth providers, created/sign-in dates, and account management."
  ),
  component: FirebaseUsersConsolePage,
});

type ViewMode = "accounts" | "all_devices" | "guests" | "signed_in";
type FilterType = "all" | "google" | "password" | "disabled" | "admin";
type SortField = "identifier" | "created" | "signedIn";

function formatRelativeTime(ts?: number): string {
  if (!ts || ts <= 0) return "—";
  const diffMs = Date.now() - ts;
  if (diffMs < 60_000) return "Just now";
  const mins = Math.floor(diffMs / 60_000);
  if (mins < 60) return `${mins}m ago`;
  const hours = Math.floor(mins / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  if (days < 30) return `${days}d ago`;
  return new Date(ts).toLocaleDateString([], { day: "2-digit", month: "short" });
}

export function FirebaseUsersConsolePage() {
  const [users, setUsers] = useState<RegisteredAppUser[]>([]);
  const [loading, setLoading] = useState(false);
  const [viewMode, setViewMode] = useState<ViewMode>("accounts");
  const [searchQuery, setSearchQuery] = useState("");
  const [activeFilter, setActiveFilter] = useState<FilterType>("all");
  const [sortField, setSortField] = useState<SortField>("created");
  const [sortAsc, setSortAsc] = useState(false);
  const [rowsPerPage, setRowsPerPage] = useState(50);
  const [currentPage, setCurrentPage] = useState(1);
  const [copiedUid, setCopiedUid] = useState<string | null>(null);

  // Live Telemetry & Auth states
  const [telemetry, setTelemetry] = useState<DeviceTelemetryStats | null>(null);
  const [permissionError, setPermissionError] = useState<string | null>(null);
  const [currentUser, setCurrentUser] = useState<User | null>(auth.currentUser);
  const [authModalOpen, setAuthModalOpen] = useState(false);

  // Add User Dialog state
  const [addUserOpen, setAddUserOpen] = useState(false);
  const [newUserEmail, setNewUserEmail] = useState("");
  const [newUserName, setNewUserName] = useState("");
  const [addingUser, setAddingUser] = useState(false);

  // Delete User Dialog state
  const [userToDelete, setUserToDelete] = useState<RegisteredAppUser | null>(null);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    const unsub = onAuthStateChanged(auth, (u) => {
      setCurrentUser(u);
      void loadUsers();
    });
    void loadUsers();
    return () => unsub();
  }, []);

  async function loadUsers() {
    setLoading(true);
    try {
      const [res, telem] = await Promise.all([
        fetchRegisteredUsers(),
        fetchDeviceTelemetryStats(),
      ]);
      setUsers(res.users);
      setPermissionError(res.permissionError || null);
      setTelemetry(telem);
    } catch {
      toast.error("Failed to load users from Firebase");
    } finally {
      setLoading(false);
    }
  }

  function handleCopyUid(uid: string) {
    navigator.clipboard.writeText(uid);
    setCopiedUid(uid);
    toast.success("User UID copied to clipboard", {
      description: uid,
    });
    setTimeout(() => setCopiedUid(null), 2000);
  }

  async function handleResetPassword(user: RegisteredAppUser) {
    try {
      await sendUserPasswordReset(user.email);
      toast.success(`Password reset email sent to ${user.email} ✉️`, {
        description: "User will receive a secure reset link in their inbox.",
      });
    } catch (err: any) {
      toast.error("Failed to send reset email: " + (err.message || "Unknown error"));
    }
  }

  async function handleToggleDisable(user: RegisteredAppUser) {
    const nextState = !user.disabled;
    try {
      await toggleUserAccountDisabled(user.uid, nextState);
      setUsers((prev) =>
        prev.map((u) => (u.uid === user.uid ? { ...u, disabled: nextState } : u))
      );
      if (nextState) {
        toast.warning(`Account disabled: ${user.email}`, {
          description: "This user is now blocked from signing into the MaQi app.",
        });
      } else {
        toast.success(`Account enabled: ${user.email}`);
      }
    } catch (err: any) {
      toast.error("Failed to update account status: " + (err.message || "Unknown error"));
    }
  }

  async function confirmDeleteUser() {
    if (!userToDelete) return;
    setDeleting(true);
    try {
      await deleteUserFromDatabase(userToDelete.uid);
      setUsers((prev) => prev.filter((u) => u.uid !== userToDelete.uid));
      toast.success(`Account deleted: ${userToDelete.email} 🗑️`);
      setUserToDelete(null);
    } catch (err: any) {
      toast.error("Failed to delete user: " + (err.message || "Unknown error"));
    } finally {
      setDeleting(false);
    }
  }

  async function handleAddUser(e: React.FormEvent) {
    e.preventDefault();
    if (!newUserEmail.trim()) {
      toast.error("Please enter a valid email address.");
      return;
    }

    setAddingUser(true);
    try {
      const created = await createNewUserInDatabase(
        newUserEmail.trim(),
        newUserName.trim() || undefined
      );
      setUsers((prev) => [created, ...prev]);
      toast.success(`User created: ${created.email} 🎉`);
      setNewUserEmail("");
      setNewUserName("");
      setAddUserOpen(false);
    } catch (err: any) {
      toast.error("Failed to add user: " + (err.message || "Unknown error"));
    } finally {
      setAddingUser(false);
    }
  }

  // Filter & Search Logic
  const filteredUsers = users
    .filter((u) => {
      // 1. Search Query
      const q = searchQuery.toLowerCase().trim();
      const matchesSearch =
        !q ||
        u.email.toLowerCase().includes(q) ||
        u.displayName.toLowerCase().includes(q) ||
        u.uid.toLowerCase().includes(q);

      if (!matchesSearch) return false;

      // 2. Filter Pills
      if (activeFilter === "google") {
        return u.providers.includes("google.com");
      }
      if (activeFilter === "password") {
        return u.providers.includes("password");
      }
      if (activeFilter === "disabled") {
        return u.disabled === true;
      }
      if (activeFilter === "admin") {
        return (
          ADMIN_EMAILS.some((ae) => ae.toLowerCase() === u.email.toLowerCase()) ||
          u.email.endsWith("@maqi.app")
        );
      }
      return true;
    })
    .sort((a, b) => {
      if (sortField === "identifier") {
        return sortAsc
          ? a.email.localeCompare(b.email)
          : b.email.localeCompare(a.email);
      }
      if (sortField === "signedIn") {
        const diff = (a.lastActiveMs || 0) - (b.lastActiveMs || 0);
        return sortAsc ? diff : -diff;
      }
      const diff = (a.createdAtMs || 0) - (b.createdAtMs || 0);
      return sortAsc ? diff : -diff;
    });

  // Counts for pills
  const googleCount = users.filter((u) => u.providers.includes("google.com")).length;
  const passwordCount = users.filter((u) => u.providers.includes("password")).length;
  const disabledCount = users.filter((u) => u.disabled === true).length;
  const adminCount = users.filter(
    (u) =>
      ADMIN_EMAILS.some((ae) => ae.toLowerCase() === u.email.toLowerCase()) ||
      u.email.endsWith("@maqi.app")
  ).length;

  // Pagination & Device Filtering
  const allDevices = telemetry?.allDevices ?? [];
  const filteredDevices = allDevices.filter((d) => {
    if (viewMode === "guests" && !d.isGuest) return false;
    if (viewMode === "signed_in" && d.isGuest) return false;
    const q = searchQuery.toLowerCase().trim();
    if (!q) return true;
    return (
      d.deviceModel.toLowerCase().includes(q) ||
      d.deviceId.toLowerCase().includes(q) ||
      (d.uid || "").toLowerCase().includes(q) ||
      d.appVersion.toLowerCase().includes(q) ||
      d.androidRelease.toLowerCase().includes(q)
    );
  });

  const isDeviceMode = viewMode !== "accounts";
  const totalItems = isDeviceMode ? filteredDevices.length : filteredUsers.length;
  const totalPages = Math.ceil(totalItems / rowsPerPage) || 1;
  const safePage = Math.min(currentPage, totalPages);
  const startIndex = (safePage - 1) * rowsPerPage;
  const endIndex = Math.min(startIndex + rowsPerPage, totalItems);
  const paginatedUsers = filteredUsers.slice(startIndex, endIndex);
  const paginatedDevices = filteredDevices.slice(startIndex, endIndex);

  return (
    <div className="space-y-4 pb-28 text-foreground selection:bg-blue-600 selection:text-white">
      {/* TOP TITLE & BREADCRUMB */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 pb-1">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold tracking-tight text-foreground">
            Users &amp; Devices
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
            Accounts, guests, and device lookup.
          </p>
        </div>

        <a
          href="https://console.firebase.google.com/project/maqi-f2c36/authentication/users"
          target="_blank"
          rel="noreferrer"
          className="inline-flex items-center gap-1.5 text-xs text-blue-400 hover:text-blue-300 font-medium transition"
        >
          Open in Firebase Console <ExternalLink className="h-3 w-3" />
        </a>
      </div>

      {/* PERMISSION ALERT WHEN NOT LOGGED INTO FIREBASE AUTH */}
      {permissionError && (
        <div className="rounded-xl border border-amber-500/40 bg-amber-500/10 p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs">
          <span className="text-amber-200">{permissionError}</span>
          <div className="flex items-center gap-2 shrink-0">
            <Button
              size="sm"
              onClick={async () => {
                try {
                  await loginWithGoogle();
                  toast.success("Signed in with Google Admin!");
                  void loadUsers();
                } catch (e: any) {
                  toast.error(e?.message || "Google sign-in failed");
                }
              }}
              className="h-7 text-xs bg-amber-500 hover:bg-amber-600 text-black font-semibold cursor-pointer"
            >
              Sign In Google
            </Button>
            <AdminAuthModal
              currentUser={currentUser}
              open={authModalOpen}
              onOpenChange={setAuthModalOpen}
              onSuccess={() => void loadUsers()}
              trigger={
                <Button size="sm" variant="outline" className="h-7 text-xs cursor-pointer">
                  Admin ID Login
                </Button>
              }
            />
          </div>
        </div>
      )}

      {/* AUDIENCE & REAL DEVICE KPI STRIP (CLICK TO SWITCH VIEW) */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <button
          type="button"
          onClick={() => {
            setViewMode("all_devices");
            setCurrentPage(1);
          }}
          className={`text-left rounded-2xl border p-3.5 transition cursor-pointer ${
            viewMode === "all_devices"
              ? "border-indigo-500/60 bg-indigo-500/10"
              : "border-border bg-secondary hover:border-border/80"
          }`}
        >
          <div className="flex items-center justify-between text-[11px] font-mono uppercase text-muted-foreground">
            <span>Real Devices</span>
            <Smartphone className="h-3.5 w-3.5 text-indigo-400" />
          </div>
          <p className="mt-1.5 text-2xl font-bold font-mono text-foreground">
            {telemetry ? telemetry.totalDevices.toLocaleString() : "—"}
          </p>
          <p className="text-[11px] text-muted-foreground mt-0.5">
            {telemetry ? `${telemetry.activeTodayCount} active (24h)` : "Emulators filtered"}
          </p>
        </button>

        <button
          type="button"
          onClick={() => {
            setViewMode("guests");
            setCurrentPage(1);
          }}
          className={`text-left rounded-2xl border p-3.5 transition cursor-pointer ${
            viewMode === "guests"
              ? "border-amber-500/60 bg-amber-500/10"
              : "border-border bg-secondary hover:border-border/80"
          }`}
        >
          <div className="flex items-center justify-between text-[11px] font-mono uppercase text-muted-foreground">
            <span>Guest Devices</span>
            <UserX className="h-3.5 w-3.5 text-amber-400" />
          </div>
          <p className="mt-1.5 text-2xl font-bold font-mono text-amber-400">
            {telemetry ? telemetry.guestDevices.toLocaleString() : "—"}
          </p>
          <p className="text-[11px] text-muted-foreground mt-0.5">
            {telemetry ? `${telemetry.guestPercentage}% browsing without login` : "No-login installs"}
          </p>
        </button>

        <button
          type="button"
          onClick={() => {
            setViewMode("signed_in");
            setCurrentPage(1);
          }}
          className={`text-left rounded-2xl border p-3.5 transition cursor-pointer ${
            viewMode === "signed_in"
              ? "border-emerald-500/60 bg-emerald-500/10"
              : "border-border bg-secondary hover:border-border/80"
          }`}
        >
          <div className="flex items-center justify-between text-[11px] font-mono uppercase text-muted-foreground">
            <span>Signed-In Devices</span>
            <UserCheck className="h-3.5 w-3.5 text-emerald-400" />
          </div>
          <p className="mt-1.5 text-2xl font-bold font-mono text-emerald-400">
            {telemetry ? telemetry.signedInDevices.toLocaleString() : "—"}
          </p>
          <p className="text-[11px] text-muted-foreground mt-0.5">
            {telemetry ? `${telemetry.activeNowCount} online (30m)` : "Linked to UID"}
          </p>
        </button>

        <button
          type="button"
          onClick={() => {
            setViewMode("accounts");
            setCurrentPage(1);
          }}
          className={`text-left rounded-2xl border p-3.5 transition cursor-pointer ${
            viewMode === "accounts"
              ? "border-blue-500/60 bg-blue-500/10"
              : "border-border bg-secondary hover:border-border/80"
          }`}
        >
          <div className="flex items-center justify-between text-[11px] font-mono uppercase text-muted-foreground">
            <span>Auth Accounts</span>
            <Users className="h-3.5 w-3.5 text-blue-400" />
          </div>
          <p className="mt-1.5 text-2xl font-bold font-mono text-foreground">
            {users.length.toLocaleString()}
          </p>
          <p className="text-[11px] text-muted-foreground mt-0.5">
            Google &amp; Email profiles
          </p>
        </button>
      </div>

      <div className="rounded-2xl border border-border bg-secondary p-3 sm:p-4 backdrop-blur-xl space-y-3">
        {/* VIEW MODE SWITCHER (ACCOUNTS VS REAL DEVICES) */}
        <div className="flex items-center gap-1.5 overflow-x-auto pb-1 text-xs no-scrollbar border-b border-border/60">
          {(
            [
              { id: "accounts", label: `Auth Accounts (${users.length})` },
              { id: "all_devices", label: `All Devices (${telemetry?.totalDevices ?? 0})` },
              { id: "guests", label: `Guest Devices (${telemetry?.guestDevices ?? 0})` },
              { id: "signed_in", label: `Signed-In Devices (${telemetry?.signedInDevices ?? 0})` },
            ] as const
          ).map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => {
                setViewMode(tab.id);
                setCurrentPage(1);
              }}
              className={`px-3 py-1.5 rounded-lg font-semibold transition cursor-pointer shrink-0 ${
                viewMode === tab.id
                  ? "bg-primary text-primary-foreground shadow-sm"
                  : "text-muted-foreground hover:text-foreground hover:bg-background/40"
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
          {/* SEARCH INPUT */}
          <div className="relative flex-1">
            <Search className="absolute left-3.5 top-3 h-4 w-4 text-muted-foreground" />
            <Input
              type="text"
              placeholder={
                isDeviceMode
                  ? "Search by device model, Android version, app version, device ID or UID"
                  : "Search by email address, display name or user UID"
              }
              value={searchQuery}
              onChange={(e) => {
                setSearchQuery(e.target.value);
                setCurrentPage(1);
              }}
              className="h-10 pl-10 pr-9 text-xs bg-secondary border-border text-foreground placeholder:text-muted-foreground focus:border-blue-500/50 font-sans rounded-xl"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => {
                  setSearchQuery("");
                  setCurrentPage(1);
                }}
                className="absolute right-3 top-3 text-muted-foreground hover:text-foreground"
              >
                <X className="h-4 w-4" />
              </button>
            )}
          </div>

          {/* ACTION BUTTONS */}
          <div className="flex items-center gap-2 shrink-0">
            <Button
              size="sm"
              onClick={() => setAddUserOpen(true)}
              className="h-10 px-4 text-xs font-semibold bg-[#1a73e8] hover:bg-[#1557b0] text-white rounded-xl shadow-lg shadow-blue-600/20 gap-1.5 cursor-pointer"
            >
              <UserPlus className="h-3.5 w-3.5" />
              Add user
            </Button>

            <Button
              variant="outline"
              size="icon"
              onClick={loadUsers}
              disabled={loading}
              title="Refresh users"
              className="h-10 w-10 border-border bg-secondary hover:bg-muted text-foreground rounded-xl cursor-pointer"
            >
              <RefreshCw className={`h-4 w-4 ${loading ? "animate-spin text-blue-400" : ""}`} />
            </Button>
          </div>
        </div>

        {/* FILTER CHIPS (ALL, GOOGLE, EMAIL, DISABLED, ADMINS — ACCOUNTS MODE) */}
        {!isDeviceMode && (
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1 text-xs no-scrollbar">
          <button
            type="button"
            onClick={() => {
              setActiveFilter("all");
              setCurrentPage(1);
            }}
            className={`px-3 py-1.5 rounded-lg font-medium transition cursor-pointer shrink-0 ${
              activeFilter === "all"
                ? "bg-blue-600/20 text-blue-400 border border-blue-500/40"
                : "bg-secondary text-muted-foreground hover:text-foreground border border-border"
            }`}
          >
            All users ({users.length})
          </button>

          <button
            type="button"
            onClick={() => {
              setActiveFilter("google");
              setCurrentPage(1);
            }}
            className={`px-3 py-1.5 rounded-lg font-medium transition cursor-pointer shrink-0 flex items-center gap-1.5 ${
              activeFilter === "google"
                ? "bg-blue-600/20 text-blue-400 border border-blue-500/40"
                : "bg-secondary text-muted-foreground hover:text-foreground border border-border"
            }`}
          >
            <GoogleGIcon className="h-3 w-3" />
            Google ({googleCount})
          </button>

          <button
            type="button"
            onClick={() => {
              setActiveFilter("password");
              setCurrentPage(1);
            }}
            className={`px-3 py-1.5 rounded-lg font-medium transition cursor-pointer shrink-0 flex items-center gap-1.5 ${
              activeFilter === "password"
                ? "bg-blue-600/20 text-blue-400 border border-blue-500/40"
                : "bg-secondary text-muted-foreground hover:text-foreground border border-border"
            }`}
          >
            <Mail className="h-3 w-3" />
            Password ({passwordCount})
          </button>

          {disabledCount > 0 && (
            <button
              type="button"
              onClick={() => {
                setActiveFilter("disabled");
                setCurrentPage(1);
              }}
              className={`px-3 py-1.5 rounded-lg font-medium transition cursor-pointer shrink-0 flex items-center gap-1.5 ${
                activeFilter === "disabled"
                  ? "bg-red-600/20 text-red-400 border border-red-500/40"
                  : "bg-secondary text-muted-foreground hover:text-foreground border border-border"
              }`}
            >
              <Ban className="h-3 w-3" />
              Disabled ({disabledCount})
            </button>
          )}

          <button
            type="button"
            onClick={() => {
              setActiveFilter("admin");
              setCurrentPage(1);
            }}
            className={`px-3 py-1.5 rounded-lg font-medium transition cursor-pointer shrink-0 flex items-center gap-1.5 ${
              activeFilter === "admin"
                ? "bg-amber-600/20 text-amber-400 border border-amber-500/40"
                : "bg-secondary text-muted-foreground hover:text-foreground border border-border"
            }`}
          >
            <ShieldCheck className="h-3 w-3" />
            Admins ({adminCount})
          </button>
        </div>
        )}
      </div>

      {/* 📱 REAL DEVICES VIEW (GUESTS & SIGNED-IN DEVICES) */}
      {isDeviceMode ? (
        <div className="rounded-2xl border border-border bg-secondary overflow-hidden shadow-xl">
          {paginatedDevices.length > 0 ? (
            <div className="divide-y divide-border/60">
              {paginatedDevices.map((d) => {
                const isLive =
                  d.lastActiveTimestamp > 0 && Date.now() - d.lastActiveTimestamp <= 30 * 60 * 1000;
                return (
                  <div
                    key={d.deviceId}
                    className="p-3.5 sm:px-4 flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 hover:bg-background/30 transition"
                  >
                    <div className="flex items-start gap-3 min-w-0">
                      <div
                        className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border ${
                          d.isGuest
                            ? "bg-amber-500/10 text-amber-400 border-amber-500/30"
                            : "bg-emerald-500/10 text-emerald-400 border-emerald-500/30"
                        }`}
                      >
                        <Cpu className="h-4 w-4" />
                      </div>
                      <div className="min-w-0">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="font-semibold text-sm text-foreground truncate">
                            {d.deviceModel}
                          </span>
                          <span
                            className={`rounded-full px-2 py-0.5 text-[10px] font-bold uppercase border ${
                              d.isGuest
                                ? "bg-amber-500/15 text-amber-300 border-amber-500/30"
                                : "bg-emerald-500/15 text-emerald-300 border-emerald-500/30"
                            }`}
                          >
                            {d.isGuest ? "Guest" : "Signed-In"}
                          </span>
                          {isLive && (
                            <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-emerald-400">
                              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400 animate-pulse" />
                              Online
                            </span>
                          )}
                        </div>
                        <div className="mt-1 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-[11px] text-muted-foreground font-mono">
                          <span>{d.androidRelease}</span>
                          <span>•</span>
                          <span>v{d.appVersion} (code {d.appVersionCode})</span>
                          <span>•</span>
                          <span className="truncate max-w-[170px]">ID: {d.deviceId}</span>
                          {d.uid && (
                            <>
                              <span>•</span>
                              <span className="text-blue-400 truncate max-w-[140px]">UID: {d.uid}</span>
                            </>
                          )}
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center justify-between sm:justify-end gap-2 shrink-0 pl-12 sm:pl-0">
                      <div className="text-right font-mono text-[11px]">
                        <p className="text-foreground font-medium">
                          {formatRelativeTime(d.lastActiveTimestamp)}
                        </p>
                        <p className="text-[10px] text-muted-foreground uppercase">{d.source}</p>
                      </div>
                      <button
                        type="button"
                        onClick={() => handleCopyUid(d.deviceId)}
                        title="Copy Device ID"
                        className="p-2 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition cursor-pointer"
                      >
                        {copiedUid === d.deviceId ? (
                          <Check className="h-3.5 w-3.5 text-emerald-400" />
                        ) : (
                          <Copy className="h-3.5 w-3.5" />
                        )}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            <div className="py-12 text-center text-xs text-muted-foreground">
              {loading
                ? "Loading telemetry devices..."
                : "No real devices matched your filter (emulators auto-excluded)."}
            </div>
          )}
        </div>
      ) : (
        <>
      {/* 👥 MOBILE FIRST CARD VIEW (VISIBLE ON PHONES: block md:hidden) */}
      <div className="block md:hidden space-y-3">
        {paginatedUsers.length > 0 ? (
          paginatedUsers.map((u) => {
            const isOwner = u.email === ADMIN_OWNER_EMAIL;
            const isAdmin =
              ADMIN_EMAILS.some((ae) => ae.toLowerCase() === u.email.toLowerCase()) ||
              u.email.endsWith("@maqi.app");
            const hasGoogle = u.providers.includes("google.com");
            const hasPassword = u.providers.includes("password");

            return (
              <div
                key={`mobile-${u.uid}`}
                className={`p-4 rounded-2xl border transition-all ${
                  u.disabled
                    ? "bg-red-950/20 border-red-500/30"
                    : "bg-secondary border-border"
                } space-y-3 shadow-lg`}
              >
                {/* Header: Avatar, Name/Email, Status Pill */}
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-center gap-2.5 min-w-0">
                    <div
                      className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-xl font-bold text-sm border ${
                        u.disabled
                          ? "bg-red-500/20 text-red-400 border-red-500/40"
                          : "bg-blue-500/10 text-blue-400 border-blue-500/20"
                      }`}
                    >
                      {(u.displayName || u.email || "?").charAt(0).toUpperCase()}
                    </div>
                    <div className="min-w-0">
                      <div className="flex items-center gap-1.5 flex-wrap">
                        <span className="font-semibold text-foreground text-sm truncate max-w-[180px]">
                          {u.displayName || u.email.split("@")[0]}
                        </span>
                        {isOwner && (
                          <span className="rounded bg-amber-500/20 text-amber-400 border border-amber-500/30 px-1.5 py-0.5 text-[9px] font-bold uppercase">
                            Owner
                          </span>
                        )}
                        {!isOwner && isAdmin && (
                          <span className="rounded bg-blue-500/20 text-blue-400 border border-blue-500/30 px-1.5 py-0.5 text-[9px] font-bold uppercase">
                            Admin
                          </span>
                        )}
                      </div>
                      <p className="text-xs text-muted-foreground truncate">{u.email}</p>
                    </div>
                  </div>

                  <span
                    className={`inline-flex items-center gap-1 text-[10px] font-bold uppercase px-2 py-0.5 rounded-full shrink-0 ${
                      u.disabled
                        ? "bg-red-500/20 text-red-400 border border-red-500/30"
                        : "bg-emerald-500/20 text-emerald-400 border border-emerald-500/30"
                    }`}
                  >
                    <span
                      className={`h-1.5 w-1.5 rounded-full ${
                        u.disabled ? "bg-red-400" : "bg-emerald-400 animate-pulse"
                      }`}
                    />
                    {u.disabled ? "Banned" : "Active"}
                  </span>
                </div>

                {/* Details row: Providers, Joined Date, UID */}
                <div className="grid grid-cols-2 gap-2 text-[11px] bg-background/50 rounded-xl p-2.5 border border-border">
                  <div>
                    <span className="text-muted-foreground block text-[10px]">Auth Method:</span>
                    <div className="flex items-center gap-1.5 mt-0.5 font-medium">
                      {hasGoogle && (
                        <span className="inline-flex items-center gap-1 text-foreground">
                          <GoogleGIcon className="h-3 w-3" /> Google
                        </span>
                      )}
                      {hasPassword && (
                        <span className="inline-flex items-center gap-1 text-foreground">
                          <Mail className="h-3 w-3" /> Email
                        </span>
                      )}
                      {!hasGoogle && !hasPassword && (
                        <span className="text-muted-foreground">Custom</span>
                      )}
                    </div>
                  </div>

                  <div>
                    <span className="text-muted-foreground block text-[10px]">Joined Date:</span>
                    <span className="font-mono text-foreground block mt-0.5">
                      {u.createdAt || "Recent"}
                    </span>
                  </div>

                  <div className="col-span-2 flex items-center justify-between pt-1 border-t border-border/50">
                    <span className="font-mono text-[10px] text-muted-foreground truncate max-w-[190px]">
                      UID: {u.uid}
                    </span>
                    <button
                      type="button"
                      onClick={() => handleCopyUid(u.uid)}
                      className="inline-flex items-center gap-1 text-[10px] font-medium text-blue-400 hover:text-blue-300 px-2 py-0.5 rounded bg-blue-500/10 active:scale-95 transition cursor-pointer"
                    >
                      {copiedUid === u.uid ? (
                        <>
                          <Check className="h-3 w-3 text-emerald-400" /> Copied
                        </>
                      ) : (
                        <>
                          <Copy className="h-3 w-3" /> Copy UID
                        </>
                      )}
                    </button>
                  </div>
                </div>

                {/* 1-Tap Mobile Action Buttons (Thumb-friendly height >= 40px) */}
                <div className="grid grid-cols-3 gap-2 pt-1">
                  {/* Ban / Unban Button */}
                  <Button
                    type="button"
                    size="sm"
                    onClick={() => handleToggleDisable(u)}
                    className={`h-10 text-xs font-semibold rounded-xl flex items-center justify-center gap-1.5 transition active:scale-95 cursor-pointer ${
                      u.disabled
                        ? "bg-emerald-600 hover:bg-emerald-500 text-white shadow-md shadow-emerald-900/30"
                        : "bg-red-600 hover:bg-red-500 text-white shadow-md shadow-red-900/30"
                    }`}
                  >
                    <Ban className="h-3.5 w-3.5" />
                    {u.disabled ? "Unban" : "Ban"}
                  </Button>

                  {/* Reset Password Button */}
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    onClick={() => handleResetPassword(u)}
                    className="h-10 text-xs font-semibold rounded-xl border-border bg-secondary hover:bg-muted text-foreground flex items-center justify-center gap-1.5 active:scale-95 cursor-pointer"
                  >
                    <KeyRound className="h-3.5 w-3.5 text-blue-400" />
                    Reset
                  </Button>

                  {/* Delete Button */}
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    onClick={() => setUserToDelete(u)}
                    className="h-10 text-xs font-semibold rounded-xl text-red-400 hover:text-red-300 hover:bg-red-500/10 flex items-center justify-center gap-1.5 active:scale-95 cursor-pointer"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Delete
                  </Button>
                </div>
              </div>
            );
          })
        ) : (
          <div className="py-10 text-center text-muted-foreground bg-secondary rounded-2xl border border-border p-6 text-xs">
            {loading ? "Loading users..." : "No users found matching query."}
          </div>
        )}
      </div>

      {/* DESKTOP TABLE VIEW (HIDDEN ON PHONES: hidden md:block) */}
      <div className="hidden md:block rounded-2xl border border-border bg-secondary overflow-hidden shadow-2xl">
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="border-b border-border bg-secondary font-medium text-muted-foreground select-none">
                <th
                  onClick={() => {
                    if (sortField === "identifier") setSortAsc(!sortAsc);
                    else {
                      setSortField("identifier");
                      setSortAsc(true);
                    }
                  }}
                  className="py-3 px-4 cursor-pointer hover:text-foreground transition font-medium"
                >
                  <div className="flex items-center gap-1">
                    <span>Identifier</span>
                    {sortField === "identifier" ? (
                      sortAsc ? (
                        <ArrowUp className="h-3.5 w-3.5 text-blue-400" />
                      ) : (
                        <ArrowDown className="h-3.5 w-3.5 text-blue-400" />
                      )
                    ) : (
                      <ArrowUpDown className="h-3 w-3 text-muted-foreground" />
                    )}
                  </div>
                </th>

                <th className="py-3 px-4 font-medium">Providers</th>

                <th
                  onClick={() => {
                    if (sortField === "created") setSortAsc(!sortAsc);
                    else {
                      setSortField("created");
                      setSortAsc(false);
                    }
                  }}
                  className="py-3 px-4 cursor-pointer hover:text-foreground transition font-medium"
                >
                  <div className="flex items-center gap-1">
                    <span>Created</span>
                    {sortField === "created" ? (
                      sortAsc ? (
                        <ArrowUp className="h-3.5 w-3.5 text-blue-400" />
                      ) : (
                        <ArrowDown className="h-3.5 w-3.5 text-blue-400" />
                      )
                    ) : (
                      <ArrowUpDown className="h-3 w-3 text-muted-foreground" />
                    )}
                  </div>
                </th>

                <th
                  onClick={() => {
                    if (sortField === "signedIn") setSortAsc(!sortAsc);
                    else {
                      setSortField("signedIn");
                      setSortAsc(false);
                    }
                  }}
                  className="py-3 px-4 cursor-pointer hover:text-foreground transition font-medium"
                >
                  <div className="flex items-center gap-1">
                    <span>Signed In</span>
                    {sortField === "signedIn" ? (
                      sortAsc ? (
                        <ArrowUp className="h-3.5 w-3.5 text-blue-400" />
                      ) : (
                        <ArrowDown className="h-3.5 w-3.5 text-blue-400" />
                      )
                    ) : (
                      <ArrowUpDown className="h-3 w-3 text-muted-foreground" />
                    )}
                  </div>
                </th>

                <th className="py-3 px-4 font-medium">User UID</th>

                <th className="py-3 px-4 text-right w-16 font-medium">Actions</th>
              </tr>
            </thead>

            <tbody className="divide-y divide-white/5 font-sans">
              {paginatedUsers.length > 0 ? (
                paginatedUsers.map((u) => {
                  const isOwner = u.email === ADMIN_OWNER_EMAIL;
                  const isAdmin =
                    ADMIN_EMAILS.some((ae) => ae.toLowerCase() === u.email.toLowerCase()) ||
                    u.email.endsWith("@maqi.app");
                  const hasGoogle = u.providers.includes("google.com");
                  const hasPassword = u.providers.includes("password");

                  return (
                    <tr
                      key={u.uid}
                      className="hover:bg-secondary transition-colors group"
                    >
                      {/* IDENTIFIER */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-2.5">
                          <div className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-secondary text-foreground font-semibold text-[11px] border border-border">
                            {(u.displayName || u.email || "?").charAt(0).toUpperCase()}
                          </div>

                          <div className="min-w-0">
                            <div className="flex items-center gap-1.5">
                              <span className="font-medium text-foreground truncate max-w-[190px] sm:max-w-[280px]">
                                {u.email}
                              </span>

                              {isOwner && (
                                <span className="rounded bg-amber-500/20 text-amber-400 border border-amber-500/30 px-1.5 py-0.2 text-[9px] font-semibold uppercase tracking-wider">
                                  Owner
                                </span>
                              )}
                              {!isOwner && isAdmin && (
                                <span className="rounded bg-blue-500/20 text-blue-400 border border-blue-500/30 px-1.5 py-0.2 text-[9px] font-semibold uppercase tracking-wider">
                                  Admin
                                </span>
                              )}
                              {u.disabled && (
                                <span className="rounded bg-red-500/20 text-red-400 border border-red-500/30 px-1.5 py-0.2 text-[9px] font-semibold uppercase tracking-wider">
                                  Disabled
                                </span>
                              )}
                            </div>

                            {u.displayName && u.displayName !== u.email && (
                              <p className="text-[10px] text-muted-foreground truncate max-w-[200px]">
                                {u.displayName}
                              </p>
                            )}
                          </div>
                        </div>
                      </td>

                      {/* PROVIDERS (GOOGLE & ENVELOPE ICONS) */}
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-2">
                          {hasGoogle && (
                            <div
                              title="Google Provider"
                              className="flex h-6 w-6 items-center justify-center rounded-full bg-secondary border border-border"
                            >
                              <GoogleGIcon className="h-3.5 w-3.5" />
                            </div>
                          )}
                          {hasPassword && (
                            <div
                              title="Password / Email Provider"
                              className="flex h-6 w-6 items-center justify-center rounded-full bg-secondary border border-border text-muted-foreground"
                            >
                              <Mail className="h-3.5 w-3.5 text-foreground" />
                            </div>
                          )}
                        </div>
                      </td>

                      {/* CREATED */}
                      <td className="py-3 px-4 text-foreground font-mono text-[11px] whitespace-nowrap">
                        {u.createdAt}
                      </td>

                      {/* SIGNED IN */}
                      <td className="py-3 px-4 text-foreground font-mono text-[11px] whitespace-nowrap">
                        {u.lastActive}
                      </td>

                      {/* USER UID + COPY BUTTON */}
                      <td className="py-3 px-4 font-mono text-[11px] text-muted-foreground whitespace-nowrap">
                        <div className="flex items-center gap-1.5">
                          <span className="truncate max-w-[130px]">{u.uid}</span>
                          <button
                            type="button"
                            onClick={() => handleCopyUid(u.uid)}
                            title="Copy UID"
                            className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-muted transition cursor-pointer"
                          >
                            {copiedUid === u.uid ? (
                              <Check className="h-3.5 w-3.5 text-emerald-400" />
                            ) : (
                              <Copy className="h-3.5 w-3.5" />
                            )}
                          </button>
                        </div>
                      </td>

                      {/* THREE-DOT ACTIONS MENU */}
                      <td className="py-3 px-4 text-right">
                        <DropdownMenu>
                          <DropdownMenuTrigger asChild>
                            <Button
                              variant="ghost"
                              size="icon"
                              className="h-8 w-8 text-muted-foreground hover:text-foreground hover:bg-muted rounded-lg cursor-pointer"
                            >
                              <MoreVertical className="h-4 w-4" />
                            </Button>
                          </DropdownMenuTrigger>

                          <DropdownMenuContent
                            align="end"
                            className="w-48 bg-secondary border border-border text-foreground text-xs shadow-2xl rounded-xl"
                          >
                            <DropdownMenuItem
                              onClick={() => handleResetPassword(u)}
                              className="gap-2 cursor-pointer py-2 hover:bg-secondary"
                            >
                              <KeyRound className="h-3.5 w-3.5 text-blue-400" />
                              Reset password
                            </DropdownMenuItem>

                            <DropdownMenuItem
                              onClick={() => handleToggleDisable(u)}
                              className="gap-2 cursor-pointer py-2 hover:bg-secondary"
                            >
                              <Ban className="h-3.5 w-3.5 text-amber-400" />
                              {u.disabled ? "Enable account" : "Disable account"}
                            </DropdownMenuItem>

                            <DropdownMenuSeparator className="bg-secondary" />

                            <DropdownMenuItem
                              onClick={() => setUserToDelete(u)}
                              className="gap-2 text-red-400 cursor-pointer py-2 hover:bg-red-500/10 hover:text-red-300"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                              Delete account
                            </DropdownMenuItem>
                          </DropdownMenuContent>
                        </DropdownMenu>
                      </td>
                    </tr>
                  );
                })
              ) : (
                <tr>
                  <td colSpan={6} className="py-12 text-center text-muted-foreground">
                    {loading ? "Loading users..." : "No users found matching query."}
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
        </>
      )}

      {/* FIREBASE STYLE FOOTER PAGINATION */}
      <div className="rounded-2xl border border-border bg-secondary flex flex-col sm:flex-row items-center justify-between gap-3 px-4 py-3 text-xs text-muted-foreground shadow-md">
          <div className="flex items-center gap-2">
            <span>Rows per page:</span>
            <select
              value={rowsPerPage}
              onChange={(e) => {
                setRowsPerPage(Number(e.target.value));
                setCurrentPage(1);
              }}
              className="bg-secondary border border-border rounded-lg px-2 py-1 text-xs text-foreground focus:outline-none cursor-pointer"
            >
              <option value={10}>10</option>
              <option value={25}>25</option>
              <option value={50}>50</option>
              <option value={100}>100</option>
            </select>
          </div>

          <div className="flex items-center gap-4">
            <span>
              {totalItems === 0 ? "0 - 0 of 0" : `${startIndex + 1} - ${endIndex} of ${totalItems}`}
            </span>

            <div className="flex items-center gap-1">
              <Button
                variant="ghost"
                size="icon"
                disabled={safePage <= 1}
                onClick={() => setCurrentPage(Math.max(1, safePage - 1))}
                className="h-8 w-8 text-muted-foreground hover:text-foreground disabled:opacity-30 rounded-lg cursor-pointer"
              >
                <ChevronLeft className="h-4 w-4" />
              </Button>
              <Button
                variant="ghost"
                size="icon"
                disabled={safePage >= totalPages}
                onClick={() => setCurrentPage(Math.min(totalPages, safePage + 1))}
                className="h-8 w-8 text-muted-foreground hover:text-foreground disabled:opacity-30 rounded-lg cursor-pointer"
              >
                <ChevronRight className="h-4 w-4" />
              </Button>
            </div>
          </div>
        </div>

      {/* DIALOG: ADD USER */}
      <Dialog open={addUserOpen} onOpenChange={setAddUserOpen}>
        <DialogContent className="glass sm:max-w-md border border-border bg-secondary p-6 backdrop-blur-2xl">
          <DialogHeader>
            <DialogTitle className="text-base font-bold text-foreground flex items-center gap-2">
              <UserPlus className="h-5 w-5 text-blue-500" />
              Add user
            </DialogTitle>
            <DialogDescription className="text-xs text-muted-foreground">
              Add a user profile document in Firestore. Use Password Reset from the actions menu to send a login link.
            </DialogDescription>
          </DialogHeader>

          <form onSubmit={handleAddUser} className="space-y-3.5 py-2">
            <div className="space-y-1.5 text-left">
              <label className="text-[11px] font-medium text-foreground">
                Email address (Identifier) *
              </label>
              <Input
                type="email"
                placeholder="user@example.com"
                value={newUserEmail}
                onChange={(e) => setNewUserEmail(e.target.value)}
                className="h-9 text-xs bg-secondary border-border text-foreground font-mono"
                required
              />
            </div>

            <div className="space-y-1.5 text-left">
              <label className="text-[11px] font-medium text-foreground">
                Display Name (Optional)
              </label>
              <Input
                type="text"
                placeholder="John Doe"
                value={newUserName}
                onChange={(e) => setNewUserName(e.target.value)}
                className="h-9 text-xs bg-secondary border-border text-foreground"
              />
            </div>

            <DialogFooter className="pt-3 gap-2">
              <Button
                type="button"
                variant="ghost"
                onClick={() => setAddUserOpen(false)}
                className="text-xs"
              >
                Cancel
              </Button>
              <Button
                type="submit"
                disabled={addingUser}
                className="text-xs font-semibold bg-[#1a73e8] hover:bg-[#1557b0] text-white"
              >
                {addingUser ? "Adding..." : "Add user"}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      {/* DIALOG: CONFIRM DELETE USER */}
      <Dialog open={Boolean(userToDelete)} onOpenChange={(open) => !open && setUserToDelete(null)}>
        <DialogContent className="glass sm:max-w-md border border-border bg-secondary p-6 backdrop-blur-2xl">
          <DialogHeader>
            <DialogTitle className="text-base font-bold text-red-400 flex items-center gap-2">
              <Trash2 className="h-5 w-5" />
              Delete user account?
            </DialogTitle>
            <DialogDescription className="text-xs text-foreground pt-1">
              Are you sure you want to delete the user account for{" "}
              <strong className="text-foreground">{userToDelete?.email}</strong> (UID:{" "}
              <code className="text-muted-foreground">{userToDelete?.uid}</code>)?
              <br />
              <br />
              This will remove the user profile, watchlist, and continue watching history. This action cannot be undone.
            </DialogDescription>
          </DialogHeader>

          <DialogFooter className="pt-3 gap-2">
            <Button
              type="button"
              variant="ghost"
              onClick={() => setUserToDelete(null)}
              className="text-xs"
            >
              Cancel
            </Button>
            <Button
              type="button"
              variant="destructive"
              disabled={deleting}
              onClick={confirmDeleteUser}
              className="text-xs font-semibold bg-red-600 hover:bg-red-700 text-white"
            >
              {deleting ? "Deleting..." : "Delete Account"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}

/**
 * Standard Colorful Google "G" icon matching Firebase Console.
 */
function GoogleGIcon({ className = "h-4 w-4" }: { className?: string }) {
  return (
    <svg className={className} viewBox="0 0 24 24">
      <path
        fill="#4285F4"
        d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"
      />
      <path
        fill="#34A853"
        d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"
      />
      <path
        fill="#FBBC05"
        d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.06H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.94l2.85-2.22.81-.63z"
      />
      <path
        fill="#EA4335"
        d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.06l3.66 2.84c.87-2.6 3.3-4.52 6.16-4.52z"
      />
    </svg>
  );
}
