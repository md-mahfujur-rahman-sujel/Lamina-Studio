import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  KeyRound,
  LogOut,
  RefreshCw,
  ShieldOff,
  Trash2,
  UploadCloud,
} from 'lucide-react';
import {
  MARKETPLACE_CATEGORIES,
  type MarketplaceCategorySlug,
  type MarketplaceThemeSummary,
  type PublisherSigningKey,
} from '../engine/marketplaceEngine';
import {
  type CreatorUser,
  clearInMemorySession,
  loginCreatorAccount,
  requestPasswordReset,
  confirmPasswordReset,
  publishWorkspaceTheme,
  registerCreatorAccount,
  revokeSigningKey,
  rotateSigningKey,
  sanitizePackageSlug,
  updateCreatorProfile,
  updateMarketplaceListing,
  withdrawMarketplaceTheme,
} from '../engine/marketplaceClient';
import {
  BUILT_IN_PRESETS,
  type PackageExportAssets,
  type ThemeConfig,
} from '../engine/themeEngine';

interface CreatorAccountPanelProps {
  config: ThemeConfig;
  exportAssets?: PackageExportAssets;
  currentUser: CreatorUser | null;
  myThemes: MarketplaceThemeSummary[];
  myKeys: PublisherSigningKey[];
  onAuthUpdated: () => Promise<void>;
  onLoggedOut: () => void;
  onBrowseMarketplace: () => void;
}

export const CreatorAccountPanel: React.FC<CreatorAccountPanelProps> = ({
  config,
  exportAssets,
  currentUser,
  myThemes,
  myKeys,
  onAuthUpdated,
  onLoggedOut,
  onBrowseMarketplace,
}) => {
  const [resetToken, setResetToken] = useState<string | null>(() =>
    typeof window === 'undefined'
      ? null
      : new URLSearchParams(window.location.hash.slice(1)).get('token') ?? new URLSearchParams(window.location.search).get('token')
  );
  const [authMode, setAuthMode] = useState<'login' | 'register' | 'forgot' | 'reset'>(resetToken ? 'reset' : 'register');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [handle, setHandle] = useState('');
  const [bio, setBio] = useState('');
  const [portfolioUrl, setPortfolioUrl] = useState('');

  const builtInPresetIds = useMemo(
    () => new Set(BUILT_IN_PRESETS.map((p) => p.config.id)),
    []
  );

  // Publish active workspace theme form state
  const [publishName, setPublishName] = useState(config.name);
  const [packageSlug, setPackageSlug] = useState(() =>
    builtInPresetIds.has(config.id) ? '' : sanitizePackageSlug(config.id)
  );
  const [packageSlugTouched, setPackageSlugTouched] = useState(false);
  const [publishDescription, setPublishDescription] = useState(
    config.description
  );
  const [publishCategory, setPublishCategory] =
    useState<MarketplaceCategorySlug>('ios-inspired');
  const [publishVersion, setPublishVersion] = useState('1.0.0');
  const [publishChangelog, setPublishChangelog] = useState(
    'Initial Standard Theme Package v2 release from Lamina Studio.'
  );
  const [publishTier, setPublishTier] = useState<
    'FREE' | 'PREMIUM' | 'SUBSCRIPTION_INCLUDED'
  >('FREE');

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    if (!currentUser || packageSlugTouched) return;
    const baseTitleSlug = sanitizePackageSlug(publishName || config.name);
    if (builtInPresetIds.has(config.id)) {
      setPackageSlug(
        sanitizePackageSlug(`${currentUser.handle}-${baseTitleSlug}`)
      );
    } else {
      setPackageSlug(sanitizePackageSlug(config.id || baseTitleSlug));
    }
  }, [
    currentUser,
    publishName,
    config.id,
    config.name,
    builtInPresetIds,
    packageSlugTouched,
  ]);

  const handleAuthSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      if (authMode === 'register') {
        await registerCreatorAccount({
          email,
          password,
          displayName,
          handle,
          bio,
          portfolioUrl,
        });
        setNotice('Creator account registered. Generate a local publisher key before publishing signed packages.');
      } else {
        await loginCreatorAccount({ email, password });
        setNotice('Signed in cleanly. Session token stored in JS memory only.');
      }
      setPassword('');
      await onAuthUpdated();
    } catch (err) {
      setError(
        err instanceof Error ? err.message : 'Authentication request failed.'
      );
    } finally {
      setBusy(false);
    }
  };

  const handlePasswordResetRequest = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const result = await requestPasswordReset(email);
      setNotice(result.message);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Password reset request failed.');
    } finally {
      setBusy(false);
    }
  };

  const handlePasswordResetConfirm = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!resetToken) {
      setError('The reset link is missing its one-time token. Request a new link.');
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await confirmPasswordReset(resetToken, newPassword);
      setResetToken(null);
      setNewPassword('');
      setAuthMode('login');
      if (typeof window !== 'undefined') window.history.replaceState({}, document.title, window.location.pathname);
      setNotice('Password updated. Sign in again with your new password.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Password reset failed.');
    } finally {
      setBusy(false);
    }
  };

  const handlePublish = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!currentUser) {
      setError('Sign in with a creator account before publishing.');
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const effectiveSlug = sanitizePackageSlug(
        packageSlug || `${currentUser.handle}-${publishName}`
      );
      const detail = await publishWorkspaceTheme({
        config,
        exportAssets,
        packageIdSlug: effectiveSlug,
        author: currentUser.displayName,
        name: publishName,
        description: publishDescription,
        categorySlug: publishCategory,
        version: publishVersion,
        changelog: publishChangelog,
        minAndroidApi: config.root.androidApiLevel,
        targetOems: [config.root.declaredManufacturer || 'Google Pixel / AOSP'],
        monetizationTier: publishTier,
      });
      setNotice(
        detail.summary.publisherSignaturePresent
          ? `Published "${detail.summary.name}" v${detail.summary.latestVersion} with a verified publisher signature.`
          : `Published "${detail.summary.name}" v${detail.summary.latestVersion} with SHA-256 integrity verification; no publisher key was available to sign it.`
      );
      await onAuthUpdated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Theme publish failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleRotateKey = async () => {
    setBusy(true);
    setError(null);
    try {
      const nextKey = await rotateSigningKey('Routine creator key rotation');
      setNotice(`Rotated publisher key to ${nextKey.keyId} (v${nextKey.keyVersion}).`);
      await onAuthUpdated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Key rotation failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleRevokeKey = async (keyId: string) => {
    setBusy(true);
    setError(null);
    try {
      await revokeSigningKey(keyId, 'Creator requested manual revocation');
      setNotice(`Revoked signing key ${keyId}. Future downloads using this key are blocked.`);
      await onAuthUpdated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Key revocation failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleWithdraw = async (themeId: string, name: string) => {
    setBusy(true);
    setError(null);
    try {
      await withdrawMarketplaceTheme(themeId);
      setNotice(`Withdrew "${name}" from public Marketplace listing.`);
      await onAuthUpdated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Withdraw failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleQuickBumpDescription = async (item: MarketplaceThemeSummary) => {
    setBusy(true);
    setError(null);
    try {
      await updateMarketplaceListing(item.themeId, {
        description: `${item.summary} (Verified Creator Update)`,
      });
      setNotice(`Updated listing metadata for "${item.name}".`);
      await onAuthUpdated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Update failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleUpdateBio = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!currentUser) return;
    setBusy(true);
    setError(null);
    try {
      await updateCreatorProfile({
        bio: bio || currentUser.bio,
        portfolioUrl: portfolioUrl || currentUser.portfolioUrl,
      });
      setNotice('Updated creator profile details.');
      await onAuthUpdated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Profile update failed.');
    } finally {
      setBusy(false);
    }
  };

  if (!currentUser) {
    return (
      <div className="max-w-xl space-y-5">
        <div className="border-b border-slate-200 pb-4">
          <h2 className="text-lg font-semibold text-slate-900">
            {authMode === 'reset' ? 'Choose a new password' : 'Creator Account & Publisher Portal'}
          </h2>
          <p className="text-sm text-slate-500 mt-0.5">
            {authMode === 'reset'
              ? 'Reset links expire after 30 minutes and can be used only once.'
              : 'Register or sign in to publish Standard Theme Packages, rotate ECDSA signing keys, and track theme downloads. Session tokens remain in memory only.'}
          </p>
        </div>

        {error && (
          <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900 flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-rose-600 shrink-0" />
            <span>{error}</span>
          </div>
        )}
        {notice && <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-xs text-emerald-900">{notice}</div>}

        {authMode !== 'reset' && <div className="flex gap-2">
          <button
            type="button"
            onClick={() => setAuthMode('register')}
            className={`px-4 py-2 text-xs font-medium rounded-lg border cursor-pointer ${
              authMode === 'register'
                ? 'bg-slate-900 text-white border-slate-900'
                : 'bg-white text-slate-600 border-slate-200'
            }`}
          >
            Register Creator Account
          </button>
          <button
            type="button"
            onClick={() => setAuthMode('login')}
            className={`px-4 py-2 text-xs font-medium rounded-lg border cursor-pointer ${
              authMode === 'login'
                ? 'bg-slate-900 text-white border-slate-900'
                : 'bg-white text-slate-600 border-slate-200'
            }`}
          >
            Sign In
          </button>
        </div>}

        <form
          onSubmit={(e) => void (authMode === 'forgot'
            ? handlePasswordResetRequest(e)
            : authMode === 'reset'
              ? handlePasswordResetConfirm(e)
              : handleAuthSubmit(e))}
          className="space-y-3"
        >
          {authMode !== 'reset' && <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">
              Email Address
            </label>
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="designer@example.com"
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
            />
          </div>}
          {(authMode === 'login' || authMode === 'register') && <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">
              Password (minimum 8 characters)
            </label>
            <input
              type="password"
              required
              minLength={8}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="••••••••"
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
            />
          </div>}
          {authMode === 'reset' && <div>
            <label className="mb-1 block text-xs font-medium text-slate-700">New password (8–128 characters)</label>
            <input type="password" required minLength={8} maxLength={128} autoComplete="new-password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm" />
          </div>}

          {authMode === 'register' && (
            <>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-medium text-slate-700 mb-1">
                    Display Name
                  </label>
                  <input
                    type="text"
                    required
                    value={displayName}
                    onChange={(e) => setDisplayName(e.target.value)}
                    placeholder="Studio Aurora"
                    className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-slate-700 mb-1">
                    Creator Handle
                  </label>
                  <input
                    type="text"
                    required
                    value={handle}
                    onChange={(e) => setHandle(e.target.value)}
                    placeholder="studio_aurora"
                    className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                  />
                </div>
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-700 mb-1">
                  Creator Bio
                </label>
                <input
                  type="text"
                  value={bio}
                  onChange={(e) => setBio(e.target.value)}
                  placeholder="Minimal glass & typography themes for Android."
                  className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                />
              </div>
            </>
          )}

          <button
            type="submit"
            disabled={busy}
            className="w-full py-2.5 px-4 text-sm font-medium text-white bg-[#007AFF] hover:bg-[#0066D6] rounded-lg transition-colors cursor-pointer"
          >
            {busy
              ? 'Processing…'
              : authMode === 'register'
                ? 'Create Creator Account & Provision Signing Key'
                : authMode === 'login'
                  ? 'Sign In to Creator Portal'
                  : authMode === 'forgot'
                    ? 'Send Password Reset Link'
                    : 'Reset Password'}
          </button>
        </form>
        {authMode === 'login' && <button type="button" onClick={() => { setAuthMode('forgot'); setError(null); setNotice(null); }} className="text-xs font-medium text-[#0066D6] hover:underline">Forgot password?</button>}
        {(authMode === 'forgot' || authMode === 'reset') && <button type="button" onClick={() => { setResetToken(null); setAuthMode('login'); setError(null); setNotice(null); if (typeof window !== 'undefined') window.history.replaceState({}, document.title, window.location.pathname); }} className="text-xs font-medium text-[#0066D6] hover:underline">Back to sign in</button>}
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-200 pb-4">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">
            {currentUser.displayName} (@{currentUser.handle})
          </h2>
          <p className="text-xs text-slate-500 mt-0.5 tabular-nums">
            {currentUser.email} · {myThemes.length} published theme(s) ·{' '}
            {currentUser.totalDownloads.toLocaleString()} total downloads
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={onBrowseMarketplace}
            className="px-3 py-2 text-xs font-medium text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg cursor-pointer"
          >
            Browse Marketplace
          </button>
          <button
            type="button"
            onClick={() => {
              clearInMemorySession();
              onLoggedOut();
            }}
            className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-medium text-rose-700 bg-rose-50 hover:bg-rose-100 rounded-lg cursor-pointer"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span>Sign Out</span>
          </button>
        </div>
      </div>

      {notice && (
        <div className="p-3.5 rounded-xl bg-emerald-50 border border-emerald-200 text-xs text-emerald-900 flex items-start gap-2">
          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
          <span>{notice}</span>
        </div>
      )}

      {error && (
        <div className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900 flex items-start gap-2">
          <AlertTriangle className="w-4 h-4 text-rose-600 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Publish Active Workspace Theme */}
        <form
          onSubmit={(e) => void handlePublish(e)}
          className="lg:col-span-6 p-5 bg-slate-50/70 border border-slate-200 rounded-xl space-y-3"
        >
          <div className="flex items-center gap-2 font-semibold text-sm text-slate-900">
            <UploadCloud className="w-4 h-4 text-[#007AFF]" />
            <span>Publish Active Lamina Studio Theme</span>
          </div>
          <p className="text-xs text-slate-500">
            Builds a validated Standard Theme Package v2 .zip with SHA-256 hashes and signs it with your active ECDSA publisher key.
          </p>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">
                Listing Title
              </label>
              <input
                type="text"
                required
                value={publishName}
                onChange={(e) => setPublishName(e.target.value)}
                className="w-full px-3 py-1.5 text-sm bg-white border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">
                Release Version (Semver)
              </label>
              <input
                type="text"
                required
                value={publishVersion}
                onChange={(e) => setPublishVersion(e.target.value)}
                className="w-full px-3 py-1.5 text-sm bg-white border border-slate-200 rounded-lg tabular-nums"
              />
            </div>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">
              Package ID Slug
            </label>
            <div className="flex items-center bg-white border border-slate-200 rounded-lg overflow-hidden">
              <span className="px-2.5 py-1.5 text-xs font-mono text-slate-500 bg-slate-100 border-r border-slate-200 shrink-0">
                org.lamina.theme.
              </span>
              <input
                type="text"
                required
                value={packageSlug}
                onChange={(e) => {
                  setPackageSlugTouched(true);
                  setPackageSlug(e.target.value);
                }}
                placeholder="my-unique-theme"
                aria-label="Package ID Slug"
                className="w-full px-2.5 py-1.5 text-xs font-mono text-slate-800 focus:outline-none"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">
                Marketplace Category
              </label>
              <select
                value={publishCategory}
                onChange={(e) =>
                  setPublishCategory(e.target.value as MarketplaceCategorySlug)
                }
                className="w-full px-3 py-1.5 text-sm bg-white border border-slate-200 rounded-lg"
              >
                {MARKETPLACE_CATEGORIES.map((c) => (
                  <option key={c.slug} value={c.slug}>
                    {c.label}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">
                Monetization Tier (Readiness)
              </label>
              <select
                value={publishTier}
                onChange={(e) =>
                  setPublishTier(e.target.value as typeof publishTier)
                }
                className="w-full px-3 py-1.5 text-sm bg-white border border-slate-200 rounded-lg"
              >
                <option value="FREE">Free</option>
                <option value="SUBSCRIPTION_INCLUDED">Lamina Pass</option>
                <option value="PREMIUM">Premium (No Live Payments)</option>
              </select>
            </div>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">
              Description
            </label>
            <textarea
              rows={2}
              value={publishDescription}
              onChange={(e) => setPublishDescription(e.target.value)}
              className="w-full px-3 py-1.5 text-sm bg-white border border-slate-200 rounded-lg"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">
              Release Changelog
            </label>
            <input
              type="text"
              value={publishChangelog}
              onChange={(e) => setPublishChangelog(e.target.value)}
              className="w-full px-3 py-1.5 text-sm bg-white border border-slate-200 rounded-lg"
            />
          </div>

          <button
            type="submit"
            disabled={busy}
            className="w-full py-2.5 px-4 text-xs font-medium text-white bg-[#007AFF] hover:bg-[#0066D6] rounded-lg cursor-pointer"
          >
            {busy ? 'Validating & Signing Package…' : 'Publish Signed Package'}
          </button>
        </form>

        {/* Publisher Signing Keys & Profile */}
        <div className="lg:col-span-6 space-y-4">
          <div className="p-5 bg-white border border-slate-200 rounded-xl space-y-3">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2 font-semibold text-sm text-slate-900">
                <KeyRound className="w-4 h-4 text-[#007AFF]" />
                <span>Publisher Signing Keys (ECDSA P-256)</span>
              </div>
              <button
                type="button"
                onClick={() => void handleRotateKey()}
                disabled={busy}
                className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-medium text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-md cursor-pointer"
              >
                <RefreshCw className="w-3 h-3" />
                <span>Rotate Key</span>
              </button>
            </div>

            <div className="space-y-2">
              {myKeys.map((k) => (
                <div
                  key={k.keyId}
                  className="p-3 rounded-lg border border-slate-200 text-xs flex items-center justify-between gap-3"
                >
                  <div className="min-w-0">
                    <div className="font-mono font-medium text-slate-800 truncate">
                      {k.keyId} · v{k.keyVersion}
                    </div>
                    <div
                      className={
                        k.revoked ? 'text-rose-600' : 'text-emerald-700'
                      }
                    >
                      {k.revoked
                        ? `Revoked (${k.revokedReason ?? 'Inactive'})`
                        : 'Active Signing Key'}
                    </div>
                  </div>
                  {!k.revoked && (
                    <button
                      type="button"
                      onClick={() => void handleRevokeKey(k.keyId)}
                      disabled={busy}
                      className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-medium text-rose-700 bg-rose-50 hover:bg-rose-100 rounded cursor-pointer shrink-0"
                    >
                      <ShieldOff className="w-3 h-3" />
                      <span>Revoke</span>
                    </button>
                  )}
                </div>
              ))}
            </div>
          </div>

          <form
            onSubmit={(e) => void handleUpdateBio(e)}
            className="p-5 bg-white border border-slate-200 rounded-xl space-y-2.5"
          >
            <div className="font-semibold text-sm text-slate-900">
              Creator Portfolio & Bio
            </div>
            <input
              type="text"
              value={bio || currentUser.bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder="Creator bio"
              className="w-full px-3 py-1.5 text-xs border border-slate-200 rounded-lg"
            />
            <input
              type="url"
              value={portfolioUrl || currentUser.portfolioUrl}
              onChange={(e) => setPortfolioUrl(e.target.value)}
              placeholder="https://portfolio.example"
              className="w-full px-3 py-1.5 text-xs border border-slate-200 rounded-lg"
            />
            <button
              type="submit"
              disabled={busy}
              className="px-3 py-1.5 text-xs font-medium text-slate-800 bg-slate-100 hover:bg-slate-200 rounded-lg cursor-pointer"
            >
              Save Profile
            </button>
          </form>
        </div>
      </div>

      {/* Published Themes Table */}
      <div className="p-5 bg-white border border-slate-200 rounded-xl space-y-3">
        <h3 className="font-semibold text-sm text-slate-900">
          My Published Marketplace Themes
        </h3>
        {myThemes.length === 0 ? (
          <p className="text-xs text-slate-500">
            You have not published any themes yet. Use the publish form above to upload your current workspace theme.
          </p>
        ) : (
          <div className="divide-y divide-slate-100">
            {myThemes.map((t) => (
              <div
                key={t.themeId}
                className="py-3 flex flex-wrap items-center justify-between gap-3 text-xs"
              >
                <div>
                  <div className="font-semibold text-slate-900">
                    {t.name}{' '}
                    <span className="font-normal text-slate-500 tabular-nums">
                      (v{t.latestVersion} · {t.moderationStatus})
                    </span>
                  </div>
                  <div className="text-slate-500 tabular-nums">
                    {t.packageId} · {t.downloadCount} downloads ·{' '}
                    {t.averageRating.toFixed(1)} ★ ({t.ratingCount})
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => void handleQuickBumpDescription(t)}
                    disabled={busy}
                    className="px-2.5 py-1.5 text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-md font-medium cursor-pointer"
                  >
                    Mark Verified Update
                  </button>
                  {t.moderationStatus !== 'WITHDRAWN' && (
                    <button
                      type="button"
                      onClick={() => void handleWithdraw(t.themeId, t.name)}
                      disabled={busy}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 text-rose-700 bg-rose-50 hover:bg-rose-100 rounded-md font-medium cursor-pointer"
                    >
                      <Trash2 className="w-3 h-3" />
                      <span>Withdraw</span>
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};
