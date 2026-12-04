import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  ArrowDownToLine,
  CheckCircle2,
  Flag,
  Heart,
  KeyRound,
  Search,
  ShieldAlert,
  Star,
  UserCheck,
} from 'lucide-react';
import {
  MARKETPLACE_CATEGORIES,
  type MarketplaceCategorySlug,
  type MarketplaceSort,
  type MarketplaceThemeDetail,
  type MarketplaceThemeSummary,
} from '../engine/marketplaceEngine';
import {
  type CreatorUser,
  downloadAndVerifyMarketplaceTheme,
  fetchMarketplaceCatalog,
  fetchMarketplaceDetail,
  marketplaceUrl,
  rateMarketplaceTheme,
  reportMarketplaceTheme,
  submitDeviceCompatibilityReport,
  toggleMarketplaceFavorite,
} from '../engine/marketplaceClient';
import { type ThemeConfig } from '../engine/themeEngine';

interface MarketplacePanelProps {
  existingPackageIds: string[];
  currentUser: CreatorUser | null;
  onImportThemeConfig: (imported: ThemeConfig, packageName: string) => void;
  onOpenCreatorPortal: () => void;
  onRefreshUser?: () => Promise<void>;
}

export const MarketplacePanel: React.FC<MarketplacePanelProps> = ({
  existingPackageIds,
  currentUser,
  onImportThemeConfig,
  onOpenCreatorPortal,
  onRefreshUser,
}) => {
  const [query, setQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState<
    MarketplaceCategorySlug | 'all'
  >('all');
  const [sort, setSort] = useState<MarketplaceSort>('popular');
  const [themes, setThemes] = useState<MarketplaceThemeSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusNotice, setStatusNotice] = useState<string | null>(null);

  const [detail, setDetail] = useState<MarketplaceThemeDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [importingId, setImportingId] = useState<string | null>(null);

  // Compatibility evidence is manually supplied and remains pending until reviewed.
  const [testManufacturer, setTestManufacturer] = useState('');
  const [testModel, setTestModel] = useState('');
  const [testAndroidVersion, setTestAndroidVersion] = useState('');
  const [testAndroidApi, setTestAndroidApi] = useState('');
  const [testOemFamily, setTestOemFamily] = useState('');
  const [testFingerprint, setTestFingerprint] = useState('');
  const [testRootEnvironment, setTestRootEnvironment] = useState<'NONE' | 'MAGISK' | 'KERNEL_SU' | 'APATCH' | 'OTHER'>('NONE');
  const [testFeatures, setTestFeatures] = useState<string[]>([]);
  const [testOutcome, setTestOutcome] = useState<'PASSED' | 'PARTIAL' | 'FAILED'>(
    'PASSED'
  );
  const [testNotes, setTestNotes] = useState('');

  // Moderation report state
  const [reportType, setReportType] = useState<
    | 'MALWARE_SUSPECT'
    | 'COPYRIGHT_INFRINGEMENT'
    | 'MISLEADING_COMPATIBILITY'
    | 'SUSPICIOUS_CREATOR'
  >('MALWARE_SUSPECT');
  const [reportDetails, setReportDetails] = useState('');

  const loadCatalog = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const items = await fetchMarketplaceCatalog({
        query,
        categorySlug: selectedCategory === 'all' ? null : selectedCategory,
        sort,
      });
      setThemes(items);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : 'Failed to load Marketplace themes.'
      );
    } finally {
      setLoading(false);
    }
  }, [query, selectedCategory, sort]);

  useEffect(() => {
    void loadCatalog();
  }, [loadCatalog]);

  const handleOpenDetail = async (themeId: string) => {
    setDetailLoading(true);
    setStatusNotice(null);
    setError(null);
    try {
      const d = await fetchMarketplaceDetail(themeId);
      setDetail(d);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : 'Unable to load theme details.'
      );
    } finally {
      setDetailLoading(false);
    }
  };

  const handleImportVerified = async (targetDetail: MarketplaceThemeDetail) => {
    setImportingId(targetDetail.summary.themeId);
    setError(null);
    setStatusNotice(null);
    try {
      const result = await downloadAndVerifyMarketplaceTheme(
        targetDetail,
        existingPackageIds
      );
      onImportThemeConfig(result.importedConfig, result.packageName);
      setStatusNotice(
        `Verified SHA-256 (${result.sha256Hex.slice(0, 12)}…) and ${
          result.signatureVerified
            ? 'ECDSA publisher signature'
            : 'unsigned checksum'
        }. Imported "${result.packageName}" with ${
          result.verifiedAssetCount
        } verified assets.`
      );
      await loadCatalog();
      const refreshed = await fetchMarketplaceDetail(
        targetDetail.summary.themeId
      );
      setDetail(refreshed);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Package import blocked.');
    } finally {
      setImportingId(null);
    }
  };

  const handleRate = async (themeId: string, score: number) => {
    if (!currentUser) {
      setError('Sign in at the Creator Portal to submit ratings.');
      return;
    }
    setError(null);
    try {
      const res = await rateMarketplaceTheme(themeId, score);
      setStatusNotice(
        `Submitted ${score}-star rating. Updated average: ${res.averageRating} (${res.ratingCount}).`
      );
      await loadCatalog();
      if (detail?.summary.themeId === themeId) {
        setDetail(await fetchMarketplaceDetail(themeId));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Rating failed.');
    }
  };

  const handleFavorite = async (themeId: string) => {
    if (!currentUser) {
      setError('Sign in at the Creator Portal to save Marketplace favorites.');
      return;
    }
    setError(null);
    try {
      await toggleMarketplaceFavorite(themeId);
      if (onRefreshUser) await onRefreshUser();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Favorite toggle failed.');
    }
  };

  const handleSubmitTestReport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!detail) return;
    if (!currentUser) {
      setError('Sign in at the Creator Portal to submit device test reports.');
      return;
    }
    if (testFeatures.length === 0) {
      setError('Select at least one feature you tested before submitting evidence.');
      return;
    }
    setError(null);
    try {
      const res = await submitDeviceCompatibilityReport(detail.summary.themeId, {
        manufacturer: testManufacturer,
        model: testModel,
        androidVersion: testAndroidVersion,
        androidApi: Number(testAndroidApi),
        oemFamily: testOemFamily,
        buildFingerprint: testFingerprint,
        rootEnvironment: testRootEnvironment,
        outcome: testOutcome,
        testedFeatures: testFeatures,
        notes: testNotes || 'Tested Standard Mode compatibility.',
      });
      setTestFeatures([]);
      setTestNotes('');
      setStatusNotice(
        `Signed compatibility evidence submitted (${res.status}). It will not appear as device-tested until an administrator reviews it.`
      );
    } catch (err) {
      setError(
        err instanceof Error ? err.message : 'Failed to submit test report.'
      );
    }
  };

  const handleSubmitModeration = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!detail) return;
    if (!currentUser) {
      setError('Sign in at the Creator Portal to file moderation reports.');
      return;
    }
    setError(null);
    try {
      const res = await reportMarketplaceTheme(detail.summary.themeId, {
        reportType,
        details: reportDetails,
      });
      setReportDetails('');
      setStatusNotice(
        `Moderation report submitted for administrator review. Current package status: ${res.moderationStatus}.`
      );
      await loadCatalog();
      setDetail(await fetchMarketplaceDetail(detail.summary.themeId));
    } catch (err) {
      setError(
        err instanceof Error ? err.message : 'Failed to submit moderation report.'
      );
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 pb-4">
        <div className="min-w-0 flex-1">
          <h2 className="text-lg font-semibold text-slate-900">
            Lamina Theme Marketplace
          </h2>
          <p className="text-sm text-slate-500 mt-0.5 max-w-3xl">
            Download SHA-256 verified, ECDSA-signed Standard Theme Packages or inspect separate creator-declared and device-tested compatibility reports.
          </p>
        </div>
        <button
          type="button"
          onClick={onOpenCreatorPortal}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-medium text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer self-start sm:self-center"
        >
          <UserCheck className="w-3.5 h-3.5" />
          <span>
            {currentUser
              ? `Creator: @${currentUser.handle}`
              : 'Creator Portal / Sign In'}
          </span>
        </button>
      </div>

      {statusNotice && (
        <div className="p-3.5 rounded-xl bg-emerald-50 border border-emerald-200 text-xs text-emerald-900 flex items-start gap-2">
          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
          <span>{statusNotice}</span>
        </div>
      )}

      {error && (
        <div className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900 flex items-start gap-2">
          <AlertTriangle className="w-4 h-4 text-rose-600 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      {/* Search & Sort Controls */}
      <div className="flex flex-col md:flex-row gap-3">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search themes, creators, or package IDs…"
            aria-label="Search Marketplace themes"
            className="w-full pl-9 pr-3 py-2 text-sm bg-white border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-[#007AFF]/20 focus:border-[#007AFF]"
          />
        </div>
        <select
          aria-label="Sort marketplace themes"
          value={sort}
          onChange={(e) => setSort(e.target.value as MarketplaceSort)}
          className="px-3 py-2 text-sm bg-white border border-slate-200 rounded-lg text-slate-700 focus:outline-none focus:border-[#007AFF]"
        >
          <option value="popular">Most Downloaded</option>
          <option value="rating">Top Rated</option>
          <option value="recent">Recently Updated</option>
          <option value="title">Alphabetical</option>
        </select>
      </div>

      {/* Category Filter Bar */}
      <div className="flex flex-wrap gap-1.5">
        <button
          type="button"
          onClick={() => setSelectedCategory('all')}
          className={`px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors cursor-pointer ${
            selectedCategory === 'all'
              ? 'bg-slate-900 text-white border-slate-900'
              : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'
          }`}
        >
          All Categories
        </button>
        {MARKETPLACE_CATEGORIES.map((cat) => (
          <button
            key={cat.slug}
            type="button"
            onClick={() => setSelectedCategory(cat.slug)}
            className={`px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors cursor-pointer ${
              selectedCategory === cat.slug
                ? 'bg-slate-900 text-white border-slate-900'
                : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'
            }`}
          >
            {cat.label}
          </button>
        ))}
      </div>

      {/* Catalog Grid + Detail Split */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        <div
          className={
            detail ? 'lg:col-span-7 space-y-3' : 'lg:col-span-12 grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4'
          }
        >
          {loading ? (
            <div className="p-6 text-sm text-slate-500 border border-slate-200 rounded-xl">
              Loading Marketplace packages…
            </div>
          ) : themes.length === 0 ? (
            <div className="p-6 text-sm text-slate-500 border border-slate-200 rounded-xl">
              No Marketplace themes match your current search or category filter.
            </div>
          ) : (
            themes.map((item) => {
              const isSelected = detail?.summary.themeId === item.themeId;
              const isFav =
                currentUser?.favoriteThemeIds?.includes(item.themeId) ?? false;
              const categoryLabel =
                MARKETPLACE_CATEGORIES.find(
                  (c) => c.slug === item.categorySlug
                )?.label ?? item.categorySlug;
              return (
                <article
                  key={item.themeId}
                  className={`p-4 rounded-xl border transition-colors bg-white flex flex-col justify-between gap-3 ${
                    isSelected
                      ? 'border-[#007AFF] ring-2 ring-[#007AFF]/15'
                      : 'border-slate-200 hover:border-slate-300'
                  }`}
                >
                  <div className="space-y-2">
                    <div className="flex items-start justify-between gap-2">
                      <div className="flex items-center gap-2.5 min-w-0">
                        <span
                          className="w-3.5 h-3.5 rounded-sm shrink-0 border border-black/10"
                          style={{ backgroundColor: item.accentHex }}
                          aria-hidden="true"
                        />
                        <h3 className="font-semibold text-slate-900 text-sm truncate">
                          {item.name}
                        </h3>
                      </div>
                      <button
                        type="button"
                        onClick={() => void handleFavorite(item.themeId)}
                        aria-label={`Favorite ${item.name}`}
                        className="p-1 text-slate-400 hover:text-rose-500 rounded cursor-pointer"
                      >
                        <Heart
                          className={`w-4 h-4 ${
                            isFav ? 'fill-rose-500 text-rose-500' : ''
                          }`}
                        />
                      </button>
                    </div>

                    <p className="text-xs text-slate-600 line-clamp-2">
                      {item.summary}
                    </p>

                    <div className="text-[11px] text-slate-500 tabular-nums space-y-0.5">
                      <div>
                        @{item.creatorHandle} · {categoryLabel} · v
                        {item.latestVersion}
                      </div>
                      <div>
                        {item.downloadCount.toLocaleString()} downloads ·{' '}
                        {item.averageRating.toFixed(1)} ★ ({item.ratingCount}) ·{' '}
                        {item.monetizationTier === 'FREE'
                          ? 'Free'
                          : item.monetizationTier === 'SUBSCRIPTION_INCLUDED'
                          ? 'Lamina Pass'
                          : `$${(item.priceCents / 100).toFixed(2)}`}
                      </div>
                      <div
                        className={
                          item.signingKeyRevoked
                            ? 'text-rose-600 font-medium'
                            : item.publisherSignaturePresent
                            ? 'text-emerald-700 font-medium'
                            : 'text-amber-700'
                        }
                      >
                        {item.signingKeyRevoked
                          ? 'Key Revoked — Blocked'
                          : item.publisherSignaturePresent
                          ? 'ECDSA Key Signed'
                          : 'Unsigned (SHA-256 Only)'}{' '}
                        · Declared API {item.declaredCompatibility.minAndroidApi}+
                        · Device Reports: {item.deviceTestedReportCount}
                      </div>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() => void handleOpenDetail(item.themeId)}
                    className="w-full py-2 px-3 text-xs font-medium text-slate-800 bg-slate-100 hover:bg-slate-200 rounded-lg transition-colors cursor-pointer"
                  >
                    Inspect Details & Compatibility
                  </button>
                </article>
              );
            })
          )}
        </div>

        {/* Detail Drawer Column */}
        {(detail || detailLoading) && (
          <aside
            aria-label="Theme package inspection"
            className="lg:col-span-5 border border-slate-200 rounded-xl p-5 bg-slate-50/70 space-y-4"
          >
            {detailLoading || !detail ? (
              <div className="text-xs text-slate-500">
                Loading package manifest and compatibility records…
              </div>
            ) : (
              <>
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <h3 className="font-semibold text-base text-slate-900">
                      {detail.summary.name}
                    </h3>
                    <div className="text-xs text-slate-500 tabular-nums mt-0.5">
                      {detail.summary.packageId} · v{detail.summary.latestVersion} ·{' '}
                      {detail.summary.creatorDisplayName}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => setDetail(null)}
                    className="text-xs text-slate-500 hover:text-slate-900 cursor-pointer"
                  >
                    Close
                  </button>
                </div>

                <p className="text-xs text-slate-600 leading-relaxed">
                  {detail.description}
                </p>

                {/* Integrity & Cryptographic Key Block */}
                <div className="p-3 bg-white border border-slate-200 rounded-lg space-y-1.5 text-xs">
                  <div className="font-medium text-slate-900 flex items-center gap-1.5">
                    <KeyRound className="w-3.5 h-3.5 text-[#007AFF]" />
                    <span>Integrity & Publisher Key Trust</span>
                  </div>
                  <div className="text-slate-600 font-mono text-[11px] break-all">
                    SHA-256: {detail.versions[0]?.sha256Hex}
                  </div>
                  <div className="text-slate-600">
                    Key ID:{' '}
                    <span className="font-mono">
                      {detail.publisherKey?.keyId ?? 'None'}
                    </span>{' '}
                    ·{' '}
                    {detail.publisherKey?.revoked ? (
                      <span className="text-rose-600 font-semibold">
                        REVOKED ({detail.publisherKey.revokedReason})
                      </span>
                    ) : detail.versions[0]?.publisherSignatureBase64 ? (
                      <span className="text-emerald-700 font-medium">
                        Active ECDSA P-256 Signature
                      </span>
                    ) : (
                      <span className="text-amber-700">
                        Unsigned Archive
                      </span>
                    )}
                  </div>
                  <div className="text-[11px] text-slate-500">
                    Monetization: {detail.monetizationReadiness.statusNote}
                  </div>
                </div>

                {/* Strict Separation: Creator-Declared vs Device-Tested */}
                <div className="grid grid-cols-1 gap-2.5">
                  <div className="p-3 bg-white border border-slate-200 rounded-lg text-xs space-y-1">
                    <div className="font-semibold text-slate-800">
                      Creator-Declared Compatibility (Unverified Claim)
                    </div>
                    <div className="text-slate-600">
                      Min API {detail.summary.declaredCompatibility.minAndroidApi}+ · OEMs:{' '}
                      {detail.summary.declaredCompatibility.targetOemFamilies.join(', ')}
                    </div>
                    <div className="text-slate-500">
                      Root Required:{' '}
                      {detail.summary.declaredCompatibility.requiresRoot
                        ? 'Yes (Requires Root Review)'
                        : 'No (Standard Mode)'}
                    </div>
                  </div>

                  <div className="p-3 bg-white border border-slate-200 rounded-lg text-xs space-y-1.5">
                    <div className="font-semibold text-slate-800">
                      Device-Tested Compatibility Reports (
                      {detail.deviceTestedReports.length})
                    </div>
                    {detail.deviceTestedReports.length === 0 ? (
                      <div className="text-amber-700">
                        No physical device test reports recorded yet for this build.
                      </div>
                    ) : (
                      detail.deviceTestedReports.slice(0, 3).map((rep) => (
                        <div
                          key={rep.id}
                          className="border-t border-slate-100 pt-1.5 text-[11px] text-slate-600"
                        >
                          <div className="font-medium text-slate-800">
                            {rep.manufacturer} {rep.model} · {rep.androidVersion} ·{' '}
                            <span
                              className={
                                rep.outcome === 'PASSED'
                                  ? 'text-emerald-700'
                                  : 'text-amber-700'
                              }
                            >
                              {rep.outcome}
                            </span>
                          </div>
                          <div className="font-mono text-[10px] text-slate-400 truncate">
                            {rep.buildFingerprint}
                          </div>
                          <div>
                            @{rep.testerHandle}: {rep.notes}
                          </div>
                        </div>
                      ))
                    )}
                  </div>
                </div>

                {/* Primary Actions */}
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={
                      importingId === detail.summary.themeId ||
                      detail.publisherKey?.revoked ||
                      detail.summary.moderationStatus === 'REVOKED_SECURITY' ||
                      detail.summary.moderationStatus === 'WITHDRAWN'
                    }
                    onClick={() => void handleImportVerified(detail)}
                    className="flex-1 inline-flex items-center justify-center gap-1.5 py-2.5 px-3 text-xs font-medium text-white bg-[#007AFF] hover:bg-[#0066D6] disabled:bg-slate-300 rounded-lg transition-colors cursor-pointer"
                  >
                    <ArrowDownToLine className="w-3.5 h-3.5" />
                    <span>
                      {importingId === detail.summary.themeId
                        ? 'Verifying & Importing…'
                        : 'Verify & Import into Studio'}
                    </span>
                  </button>
                  {detail.versions[0] && (
                    <a
                      href={marketplaceUrl(detail.versions[0].archiveUrl)}
                      className="inline-flex items-center justify-center py-2.5 px-3 text-xs font-medium text-slate-700 bg-white border border-slate-200 hover:bg-slate-100 rounded-lg transition-colors"
                    >
                      Download .zip
                    </a>
                  )}
                </div>

                {/* Rate Theme */}
                <div className="p-3 bg-white border border-slate-200 rounded-lg flex items-center justify-between gap-2">
                  <span className="text-xs font-medium text-slate-700">
                    Rate Release
                  </span>
                  <div className="flex items-center gap-1">
                    {[1, 2, 3, 4, 5].map((star) => (
                      <button
                        key={star}
                        type="button"
                        onClick={() =>
                          void handleRate(detail.summary.themeId, star)
                        }
                        aria-label={`Rate ${star} stars`}
                        className="p-1 text-amber-500 hover:scale-110 transition-transform cursor-pointer"
                      >
                        <Star className="w-3.5 h-3.5 fill-amber-400" />
                      </button>
                    ))}
                  </div>
                </div>

                {/* Version History */}
                <div className="p-3 bg-white border border-slate-200 rounded-lg space-y-1 text-xs">
                  <div className="font-semibold text-slate-800">
                    Version History
                  </div>
                  {detail.versions.map((ver) => (
                    <div
                      key={ver.version}
                      className="flex items-center justify-between text-[11px] text-slate-600 tabular-nums"
                    >
                      <span>
                        v{ver.version} · {ver.changelog}
                      </span>
                      <span className="text-slate-400">
                        {(ver.sizeBytes / 1024).toFixed(1)} KB
                      </span>
                    </div>
                  ))}
                </div>

                {/* Submit signed evidence for review */}
                <form
                  onSubmit={(e) => void handleSubmitTestReport(e)}
                  className="p-3 bg-white border border-slate-200 rounded-lg space-y-2 text-xs"
                >
                  <div className="font-semibold text-slate-800">
                    Submit Compatibility Evidence
                  </div>
                  <p className="text-slate-500">Enter values from a device you actually tested. This form does not scan hardware; a publisher signature identifies the submitting account, and an administrator must review the report before it appears as device-tested.</p>
                  <div className="grid grid-cols-2 gap-2">
                    <input
                      type="text"
                      value={testManufacturer}
                      onChange={(e) => setTestManufacturer(e.target.value)}
                      placeholder="Manufacturer"
                      required
                      className="px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                    />
                    <input
                      type="text"
                      value={testModel}
                      onChange={(e) => setTestModel(e.target.value)}
                      placeholder="Device Model"
                      required
                      className="px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                    />
                    <input
                      type="text"
                      value={testAndroidVersion}
                      onChange={(e) => setTestAndroidVersion(e.target.value)}
                      placeholder="Android version (e.g. 15)"
                      required
                      className="px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                    />
                    <input
                      type="number"
                      min="21"
                      max="100"
                      value={testAndroidApi}
                      onChange={(e) => setTestAndroidApi(e.target.value)}
                      placeholder="Android API level"
                      required
                      className="px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                    />
                  </div>
                  <input
                    type="text"
                    value={testOemFamily}
                    onChange={(e) => setTestOemFamily(e.target.value)}
                    placeholder="OEM family / software (e.g. Samsung One UI)"
                    required
                    className="w-full px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                  />
                  <input
                    type="text"
                    value={testFingerprint}
                    onChange={(e) => setTestFingerprint(e.target.value)}
                    placeholder="Exact Build Fingerprint"
                    required
                    className="w-full px-2.5 py-1.5 border border-slate-200 rounded font-mono text-[11px]"
                  />
                  <div className="flex gap-2">
                    <select
                      value={testRootEnvironment}
                      onChange={(e) => setTestRootEnvironment(e.target.value as typeof testRootEnvironment)}
                      className="px-2 py-1.5 border border-slate-200 rounded text-xs"
                    >
                      <option value="NONE">Non-rooted</option>
                      <option value="MAGISK">Magisk</option>
                      <option value="KERNEL_SU">KernelSU</option>
                      <option value="APATCH">APatch</option>
                      <option value="OTHER">Other root</option>
                    </select>
                    <select
                      value={testOutcome}
                      onChange={(e) =>
                        setTestOutcome(
                          e.target.value as 'PASSED' | 'PARTIAL' | 'FAILED'
                        )
                      }
                      className="px-2 py-1.5 border border-slate-200 rounded text-xs"
                    >
                      <option value="PASSED">PASSED</option>
                      <option value="PARTIAL">PARTIAL</option>
                      <option value="FAILED">FAILED</option>
                    </select>
                    <input
                      type="text"
                      value={testNotes}
                      onChange={(e) => setTestNotes(e.target.value)}
                      placeholder="Test observations…"
                      className="flex-1 px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                    />
                  </div>
                  <div className="flex flex-wrap gap-x-3 gap-y-1 text-slate-600">
                    {[
                      ['package_import', 'Package import'],
                      ['launcher_preview', 'Launcher preview'],
                      ['wallpaper', 'Wallpaper'],
                      ['typography', 'Typography'],
                      ['widgets', 'Widgets'],
                    ].map(([value, label]) => (
                      <label key={value} className="inline-flex items-center gap-1">
                        <input
                          type="checkbox"
                          checked={testFeatures.includes(value)}
                          onChange={(e) => setTestFeatures((current) => e.target.checked ? [...current, value] : current.filter((feature) => feature !== value))}
                        />
                        {label}
                      </label>
                    ))}
                  </div>
                  <button
                    type="submit"
                    className="w-full py-1.5 px-3 bg-slate-900 text-white rounded-md font-medium hover:bg-slate-800 cursor-pointer"
                  >
                    Submit Signed Evidence for Review
                  </button>
                </form>

                {/* Moderation & Security Flagging */}
                <form
                  onSubmit={(e) => void handleSubmitModeration(e)}
                  className="p-3 bg-white border border-slate-200 rounded-lg space-y-2 text-xs"
                >
                  <div className="font-semibold text-slate-800 flex items-center gap-1.5">
                    <ShieldAlert className="w-3.5 h-3.5 text-rose-600" />
                    <span>Moderation & Security Report</span>
                  </div>
                  <select
                    value={reportType}
                    onChange={(e) =>
                      setReportType(e.target.value as typeof reportType)
                    }
                    className="w-full px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                  >
                    <option value="MALWARE_SUSPECT">
                      Suspicious Payload / Policy Violation
                    </option>
                    <option value="COPYRIGHT_INFRINGEMENT">
                      Copyright / Asset Claim
                    </option>
                    <option value="MISLEADING_COMPATIBILITY">
                      Misleading Device Compatibility
                    </option>
                    <option value="SUSPICIOUS_CREATOR">
                      Flag Suspicious Creator Behavior
                    </option>
                  </select>
                  <input
                    type="text"
                    value={reportDetails}
                    onChange={(e) => setReportDetails(e.target.value)}
                    placeholder="Reason for moderation review (min 6 chars)…"
                    className="w-full px-2.5 py-1.5 border border-slate-200 rounded text-xs"
                  />
                  <button
                    type="submit"
                    className="w-full inline-flex items-center justify-center gap-1.5 py-1.5 px-3 text-rose-700 bg-rose-50 hover:bg-rose-100 border border-rose-200 rounded-md font-medium cursor-pointer"
                  >
                    <Flag className="w-3 h-3" />
                    <span>Submit Moderation Report</span>
                  </button>
                </form>
              </>
            )}
          </aside>
        )}
      </div>
    </div>
  );
};
