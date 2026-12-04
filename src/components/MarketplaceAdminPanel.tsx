import React, { useCallback, useEffect, useState } from 'react';
import {
  fetchAdminReviewQueues,
  scanAdminPackageVersion,
  resolveAdminModerationReport,
  reviewAdminCompatibilitySubmission,
  reviewAdminRootTheme,
  type AdminReviewQueues,
  type ModerationThemeAction,
} from '../engine/marketplaceClient';

const emptyQueues: AdminReviewQueues = { compatibility: [], root: [], reports: [], malware: [] };

export const MarketplaceAdminPanel: React.FC = () => {
  const [queues, setQueues] = useState<AdminReviewQueues>(emptyQueues);
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [note, setNote] = useState('Reviewed against submitted evidence.');
  const [listingActions, setListingActions] = useState<Record<string, ModerationThemeAction>>({});
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setQueues(await fetchAdminReviewQueues());
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not load moderation queues.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void refresh(); }, [refresh]);

  const act = async (id: string, action: () => Promise<void>) => {
    if (note.trim().length < 6) {
      setError('Enter a review note of at least six characters.');
      return;
    }
    setBusyId(id);
    setError(null);
    try {
      await action();
      await refresh();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Review action failed.');
    } finally {
      setBusyId(null);
    }
  };

  return (
    <section className="mx-auto max-w-5xl space-y-5 p-5">
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-[#007AFF]">Marketplace operations</p>
          <h1 className="mt-1 text-2xl font-semibold text-slate-900">Review queues</h1>
          <p className="mt-1 max-w-2xl text-sm text-slate-600">Approval actions are enforced by the backend administrator role and recorded in the moderation audit log.</p>
        </div>
        <button type="button" onClick={() => void refresh()} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-700 hover:bg-slate-50">Refresh queues</button>
      </header>

      {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 p-3 text-sm text-rose-800">{error}</div>}
      {loading && <p className="text-sm text-slate-500">Loading moderation queues…</p>}

      <label className="block space-y-1 text-sm text-slate-700">
        Review note (required for every decision)
        <input value={note} onChange={(event) => setNote(event.target.value)} maxLength={2000} className="w-full rounded-lg border border-slate-200 px-3 py-2" />
      </label>

      <QueueSection title={`Compatibility evidence (${queues.compatibility.length})`}>
        {queues.compatibility.map((item) => (
          <article key={item.submissionId} className="rounded-xl border border-slate-200 bg-white p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 className="font-semibold text-slate-900">{item.manufacturer} {item.model} · {item.androidVersion} / API {item.androidApi}</h3>
                <p className="mt-1 text-xs text-slate-600">{item.oemFamily} · {item.rootEnvironment} · submitted {new Date(item.createdAt).toLocaleString()}</p>
                <p className="mt-1 break-all font-mono text-[11px] text-slate-500">{item.buildFingerprint}</p>
                <p className="mt-2 text-sm text-slate-700">Result: {item.outcome} · Features: {item.testedFeatures.join(', ') || 'none listed'}</p>
                <p className="mt-1 text-sm text-slate-600">{item.notes}</p>
                <p className="mt-2 break-all font-mono text-[10px] text-slate-400">Evidence SHA-256: {item.evidenceSha256}</p>
                <p className="text-[11px] text-amber-700">Publisher signature authenticates the submitting account, not the physical device. Verify the reported evidence before approval.</p>
              </div>
              <DecisionButtons disabled={busyId === item.submissionId} onApprove={() => void act(item.submissionId, () => reviewAdminCompatibilitySubmission(item.submissionId, true, note))} onReject={() => void act(item.submissionId, () => reviewAdminCompatibilitySubmission(item.submissionId, false, note))} />
            </div>
          </article>
        ))}
        {!loading && queues.compatibility.length === 0 && <Empty>There are no compatibility reports awaiting review.</Empty>}
      </QueueSection>

      <QueueSection title={`Packages needing malware scan (${queues.malware.length})`}>
        {queues.malware.map((item) => {
          const id = `${item.themeId}:${item.version}`;
          return (
            <article key={id} className="flex flex-wrap items-start justify-between gap-3 rounded-xl border border-amber-200 bg-white p-4">
              <div>
                <h3 className="font-semibold text-slate-900">Theme {item.themeId} · v{item.version}</h3>
                <p className="mt-1 text-sm text-amber-800">{item.status}: {item.summary}</p>
                <p className="mt-1 break-all font-mono text-[10px] text-slate-400">SHA-256 {item.sha256} · {(item.byteSize / 1024).toFixed(1)} KB</p>
                <p className="mt-1 text-[11px] text-slate-500">Only a successful ClamAV scan marks this package clean and makes it eligible for public distribution.</p>
              </div>
              <button disabled={busyId === id} onClick={() => void act(id, () => scanAdminPackageVersion(item.themeId, item.version))} className="rounded-lg bg-[#007AFF] px-3 py-2 text-xs font-medium text-white disabled:opacity-50">Run malware scan</button>
            </article>
          );
        })}
        {!loading && queues.malware.length === 0 && <Empty>All retained package versions have a successful scan.</Empty>}
      </QueueSection>

      <QueueSection title={`Root package review (${queues.root.length})`}>
        {queues.root.map((item) => (
          <article key={item.themeId} className="rounded-xl border border-amber-200 bg-white p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h3 className="font-semibold text-slate-900">{item.name} · v{item.latestVersion ?? 'unknown'}</h3>
                <p className="mt-1 text-sm text-slate-600">{item.packageId} · {item.description}</p>
                <p className="mt-2 text-xs text-slate-600">Signature verified at publish: {item.signatureVerifiedAtPublish ? 'yes' : 'no'} · signing key: {item.signingKeyId ?? 'missing'}</p>
                <p className="break-all font-mono text-[10px] text-slate-400">Archive SHA-256: {item.sha256 ?? 'missing'}</p>
                <p className="mt-1 text-[11px] text-amber-800">Approval performs a fresh signature and archive integrity check on the server. Review the declarative modification package and rollback plan independently.</p>
              </div>
              <DecisionButtons disabled={busyId === item.themeId} onApprove={() => void act(item.themeId, () => reviewAdminRootTheme(item.themeId, true, note))} onReject={() => void act(item.themeId, () => reviewAdminRootTheme(item.themeId, false, note))} />
            </div>
          </article>
        ))}
        {!loading && queues.root.length === 0 && <Empty>There are no root packages awaiting review.</Empty>}
      </QueueSection>

      <QueueSection title={`Abuse reports (${queues.reports.length})`}>
        {queues.reports.map((item) => (
          <article key={item.reportId} className="flex flex-wrap items-start justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4">
            <div>
              <h3 className="font-semibold text-slate-900">{item.reportType}</h3>
              <p className="mt-1 text-xs text-slate-500">Theme {item.themeId} · {new Date(item.createdAt).toLocaleString()}</p>
              <p className="mt-2 whitespace-pre-wrap text-sm text-slate-700">{item.details}</p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <select
                aria-label="Listing action when resolving"
                value={listingActions[item.reportId] ?? 'NONE'}
                onChange={(event) => setListingActions((current) => ({ ...current, [item.reportId]: event.target.value as ModerationThemeAction }))}
                className="rounded-lg border border-slate-200 bg-white px-2 py-2 text-xs text-slate-700"
              >
                <option value="NONE">Leave listing as is</option>
                <option value="HOLD">Hold listing for review</option>
                <option value="REVOKE_SECURITY">Revoke for security</option>
                <option value="RESTORE">Restore listing</option>
              </select>
              <button disabled={busyId === item.reportId} onClick={() => void act(item.reportId, () => resolveAdminModerationReport(item.reportId, 'RESOLVED', note, listingActions[item.reportId]))} className="rounded-lg bg-emerald-700 px-3 py-2 text-xs font-medium text-white disabled:opacity-50">Resolve</button>
              <button disabled={busyId === item.reportId} onClick={() => void act(item.reportId, () => resolveAdminModerationReport(item.reportId, 'REJECTED', note))} className="rounded-lg border border-slate-200 px-3 py-2 text-xs font-medium text-slate-700 disabled:opacity-50">Reject</button>
            </div>
          </article>
        ))}
        {!loading && queues.reports.length === 0 && <Empty>There are no open abuse reports.</Empty>}
      </QueueSection>
    </section>
  );
};

const QueueSection: React.FC<React.PropsWithChildren<{ title: string }>> = ({ title, children }) => (
  <section className="space-y-3">
    <h2 className="text-lg font-semibold text-slate-900">{title}</h2>
    {children}
  </section>
);

const Empty: React.FC<React.PropsWithChildren> = ({ children }) => (
  <p className="rounded-xl border border-dashed border-slate-300 p-4 text-sm text-slate-500">{children}</p>
);

const DecisionButtons: React.FC<{ disabled: boolean; onApprove: () => void; onReject: () => void }> = ({ disabled, onApprove, onReject }) => (
  <div className="flex shrink-0 gap-2">
    <button disabled={disabled} onClick={onApprove} className="rounded-lg bg-[#007AFF] px-3 py-2 text-xs font-medium text-white disabled:opacity-50">Approve</button>
    <button disabled={disabled} onClick={onReject} className="rounded-lg border border-slate-200 px-3 py-2 text-xs font-medium text-slate-700 disabled:opacity-50">Reject</button>
  </div>
);
