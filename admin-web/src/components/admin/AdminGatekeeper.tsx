import { useState } from "react";
import {
  Lock,
  LogIn,
  Mail,
  ShieldCheck,
  Eye,
  EyeOff,
} from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

interface AdminGatekeeperProps {
  onAuthenticated: (adminEmail?: string) => void;
  needsClaim?: boolean;
}

export function AdminGatekeeper({ onAuthenticated, needsClaim = false }: AdminGatekeeperProps) {
  const [adminId, setAdminId] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [rememberMe, setRememberMe] = useState(true);
  const [loading, setLoading] = useState(false);

  async function handleServerAuth(e: React.FormEvent) {
    e.preventDefault();
    const idInput = adminId.trim();
    const passInput = password;

    if (!idInput || !passInput) {
      toast.error("Please enter your Admin ID and Password.");
      return;
    }

    if (needsClaim && passInput.length < 8) {
      toast.error("Initial setup password must be at least 8 characters.");
      return;
    }

    setLoading(true);
    try {
      const endpoint = needsClaim ? "/api/auth/claim" : "/api/auth/login";
      const res = await fetch(endpoint, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          adminId: idInput,
          password: passInput,
          rememberMe,
        }),
      });

      const data = (await res.json().catch(() => null)) as {
        authenticated?: boolean;
        email?: string;
        error?: string;
      } | null;

      if (!res.ok || !data?.authenticated) {
        toast.error(data?.error || "Invalid Admin ID or Password.");
        return;
      }

      toast.success("Security Clearance Verified", {
        description: `Signed in via Vercel server session as ${data.email || idInput}`,
      });
      onAuthenticated(data.email || idInput);
    } catch {
      toast.error("Unable to reach authentication server. Please try again.");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="relative min-h-screen w-full flex items-center justify-center bg-black px-4 py-8 selection:bg-red-600 selection:text-white overflow-hidden">
      <div className="absolute -top-40 left-1/2 -translate-x-1/2 h-[500px] w-[500px] rounded-full bg-red-600/15 blur-[130px] pointer-events-none" />
      <div className="absolute -bottom-40 left-1/2 -translate-x-1/2 h-[450px] w-[450px] rounded-full bg-amber-500/10 blur-[120px] pointer-events-none" />

      <div className="relative z-10 w-full max-w-md rounded-3xl border border-white/10 bg-neutral-950/90 p-6 sm:p-8 shadow-2xl backdrop-blur-3xl">
        <div className="flex flex-col items-center text-center space-y-3 mb-6">
          <div className="flex h-12 w-12 items-center justify-center rounded-xl bg-gradient-to-br from-red-600 to-neutral-900 text-white shadow-lg shadow-red-600/20 border border-red-500/30">
            <ShieldCheck className="h-6 w-6 text-white" />
          </div>
          <div>
            <h1 className="text-xl font-bold tracking-tight text-white font-display">
              {needsClaim ? "Setup Console" : "MaQi Console"}
            </h1>
          </div>
        </div>

        <form onSubmit={handleServerAuth} className="space-y-4">
          <div className="space-y-1.5 text-left">
            <label className="text-[11px] font-medium text-neutral-300 flex items-center gap-1.5">
              <Mail className="h-3.5 w-3.5 text-red-500" />
              Admin ID / Email
            </label>
            <Input
              type="text"
              autoComplete="username"
              placeholder="Enter authorized admin ID or email"
              value={adminId}
              onChange={(e) => setAdminId(e.target.value)}
              className="h-10 text-xs bg-neutral-900/80 border-white/10 font-mono text-white placeholder:text-neutral-500 focus:border-red-500/50"
              required
            />
          </div>

          <div className="space-y-1.5 text-left">
            <label className="text-[11px] font-medium text-neutral-300 flex items-center gap-1.5">
              <Lock className="h-3.5 w-3.5 text-red-500" />
              Security Password
            </label>
            <div className="relative">
              <Input
                type={showPassword ? "text" : "password"}
                autoComplete={needsClaim ? "new-password" : "current-password"}
                placeholder={needsClaim ? "Create admin password (min 8 chars)" : "Enter server security password"}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                className="h-10 text-xs bg-neutral-900/80 border-white/10 pr-10 font-mono text-white placeholder:text-neutral-500 focus:border-red-500/50"
                required
              />
              <button
                type="button"
                aria-label={showPassword ? "Hide password" : "Show password"}
                onClick={() => setShowPassword(!showPassword)}
                className="absolute right-3 top-3 text-neutral-400 hover:text-white"
              >
                {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </div>

          <div className="flex items-center justify-between pt-1">
            <label className="flex items-center gap-2 cursor-pointer text-xs text-neutral-300">
              <input
                type="checkbox"
                checked={rememberMe}
                onChange={(e) => setRememberMe(e.target.checked)}
                className="rounded border-white/20 bg-neutral-900 text-red-600 focus:ring-red-500 h-3.5 w-3.5"
              />
              <span className="text-[11px] text-neutral-400">Keep signed in for 7 days</span>
            </label>
          </div>

          <Button
            type="submit"
            disabled={loading}
            className="w-full h-11 gap-2 text-xs font-semibold bg-red-600 hover:bg-red-700 text-white shadow-xl shadow-red-600/30 transition-all cursor-pointer"
          >
            <LogIn className="h-4 w-4" />
            {loading ? "Signing in..." : needsClaim ? "Create & Sign In" : "Sign In"}
          </Button>
        </form>
      </div>
    </div>
  );
}
