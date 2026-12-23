import { useState } from "react";
import { KeyRound, Lock, LogIn, LogOut, Mail, ShieldCheck, UserCheck, Eye, EyeOff } from "lucide-react";
import { toast } from "sonner";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle, DialogTrigger } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { loginWithEmailPassword, loginWithGoogle, logoutUser, isUserAdmin } from "@/lib/firebase";
import type { User } from "firebase/auth";

interface AdminAuthModalProps {
  currentUser: User | null;
  trigger?: React.ReactNode;
  open?: boolean;
  onOpenChange?: (open: boolean) => void;
  onSuccess?: () => void;
}

export function AdminAuthModal({
  currentUser,
  trigger,
  open: controlledOpen,
  onOpenChange: setControlledOpen,
  onSuccess,
}: AdminAuthModalProps) {
  const [internalOpen, setInternalOpen] = useState(false);
  const isControlled = controlledOpen !== undefined;
  const isOpen = isControlled ? controlledOpen : internalOpen;
  const setIsOpen = isControlled ? setControlledOpen! : setInternalOpen;

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);

  async function handleGoogleAuth() {
    setLoading(true);
    try {
      const u = await loginWithGoogle();
      if (!isUserAdmin(u.email)) {
        await logoutUser();
        toast.error(`Access denied: ${u.email} is not an authorized Firebase Admin.`);
        return;
      }
      toast.success(`Firebase synced as ${u.email}`);
      setIsOpen(false);
      onSuccess?.();
    } catch (err: any) {
      toast.error(err?.message || "Google sign-in failed");
    } finally {
      setLoading(false);
    }
  }

  async function handleEmailAuth(e: React.FormEvent) {
    e.preventDefault();
    if (!email.trim() || !password.trim()) {
      toast.error("Please enter both Email and Password.");
      return;
    }

    setLoading(true);
    try {
      const u = await loginWithEmailPassword(email.trim(), password);
      if (!isUserAdmin(u.email)) {
        await logoutUser();
        toast.error(`Access denied: ${u.email} is not an authorized Firebase Admin.`);
        return;
      }
      toast.success(`Firebase synced as ${u.email}`);
      setIsOpen(false);
      onSuccess?.();
    } catch (err: any) {
      const code = err.code || "";
      if (code === "auth/invalid-credential" || code === "auth/wrong-password" || code === "auth/user-not-found") {
        toast.error("Invalid Firebase Admin Email or Password.");
      } else {
        toast.error("Firebase sign-in failed: " + (err.message || "Unknown error"));
      }
    } finally {
      setLoading(false);
    }
  }

  async function handleSignOut() {
    await logoutUser();
    toast("Firebase session disconnected");
    setIsOpen(false);
  }

  return (
    <Dialog open={isOpen} onOpenChange={setIsOpen}>
      {trigger && <DialogTrigger asChild>{trigger}</DialogTrigger>}
      <DialogContent className="glass sm:max-w-md border-border/60 bg-neutral-950/95 p-6 backdrop-blur-2xl">
        <DialogHeader className="text-left space-y-1.5">
          <div className="flex items-center gap-2">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary/20 text-primary">
              <KeyRound className="h-4 w-4" />
            </div>
            <DialogTitle className="text-base font-bold">Firebase Admin Sync</DialogTitle>
          </div>
          <DialogDescription className="text-xs text-muted-foreground">
            Link your authorized Firebase Admin Google account to read/write live Firestore &amp; RTDB data.
          </DialogDescription>
        </DialogHeader>

        {currentUser ? (
          <div className="space-y-4 py-2">
            <div className="rounded-xl border border-primary/30 bg-primary/10 p-3.5 flex items-center justify-between">
              <div className="flex items-center gap-2.5 min-w-0">
                <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-primary text-white font-bold text-xs">
                  {(currentUser.email || "A").charAt(0).toUpperCase()}
                </div>
                <div className="min-w-0">
                  <p className="text-xs font-semibold truncate text-foreground">{currentUser.email}</p>
                  <p className="text-[10px] text-emerald-400 font-medium flex items-center gap-1">
                    <UserCheck className="h-3 w-3" />
                    {isUserAdmin(currentUser.email) ? "Verified Admin Access" : "Signed In (Non-Admin)"}
                  </p>
                </div>
              </div>
              <Button size="sm" variant="outline" onClick={handleSignOut} className="h-8 gap-1 text-xs shrink-0">
                <LogOut className="h-3 w-3" /> Disconnect
              </Button>
            </div>
          </div>
        ) : (
          <div className="w-full space-y-4 pt-1">
            <Button
              type="button"
              disabled={loading}
              onClick={handleGoogleAuth}
              className="w-full h-10 gap-2 text-xs font-semibold bg-amber-500 hover:bg-amber-600 text-black"
            >
              <ShieldCheck className="h-4 w-4" />
              Continue with Authorized Google Admin
            </Button>

            <div className="relative flex py-1 items-center">
              <div className="flex-grow border-t border-border/50" />
              <span className="shrink mx-3 text-[10px] uppercase tracking-wider text-muted-foreground">
                or Firebase Email
              </span>
              <div className="flex-grow border-t border-border/50" />
            </div>

            <form onSubmit={handleEmailAuth} className="space-y-3">
              <div className="space-y-1">
                <label className="text-[11px] font-medium text-muted-foreground flex items-center gap-1">
                  <Mail className="h-3 w-3 text-primary" /> Authorized Email
                </label>
                <Input
                  type="email"
                  placeholder="jojo219884@gmail.com"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  className="h-9 text-xs font-mono"
                  required
                />
              </div>

              <div className="space-y-1">
                <label className="text-[11px] font-medium text-muted-foreground flex items-center gap-1">
                  <Lock className="h-3 w-3 text-primary" /> Firebase Password
                </label>
                <div className="relative">
                  <Input
                    type={showPassword ? "text" : "password"}
                    placeholder="Enter Firebase password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    className="h-9 text-xs pr-8 font-mono"
                    required
                  />
                  <button
                    type="button"
                    aria-label={showPassword ? "Hide password" : "Show password"}
                    onClick={() => setShowPassword(!showPassword)}
                    className="absolute right-2.5 top-2.5 text-muted-foreground hover:text-foreground"
                  >
                    {showPassword ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                  </button>
                </div>
              </div>

              <Button type="submit" variant="outline" disabled={loading} className="w-full gap-2 mt-2 h-9 text-xs font-semibold">
                <LogIn className="h-3.5 w-3.5" />
                {loading ? "Authenticating..." : "Sign In to Firebase"}
              </Button>
            </form>
          </div>
        )}

        <div className="rounded-xl border border-border/40 bg-secondary/30 p-2.5 text-[11px] text-muted-foreground flex items-center gap-2">
          <ShieldCheck className="h-4 w-4 text-emerald-400 shrink-0" />
          <span>Strict email verification &amp; owner whitelist enforced by Firestore &amp; RTDB rules.</span>
        </div>
      </DialogContent>
    </Dialog>
  );
}
