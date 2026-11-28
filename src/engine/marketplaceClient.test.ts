import assert from 'node:assert/strict';
import test from 'node:test';
import { canonicalCompatibilityEvidenceBytes } from './marketplaceClient.ts';

test('compatibility evidence canonical bytes match the signed API contract', () => {
  const bytes = canonicalCompatibilityEvidenceBytes('theme-123', {
    manufacturer: ' Google ',
    model: 'Pixel 9',
    androidVersion: 'Android 15',
    androidApi: 35,
    oemFamily: 'Google Pixel / AOSP',
    buildFingerprint: 'google/pixel/pixel:15/build:user/release-keys',
    rootEnvironment: 'none',
    outcome: 'passed',
    testedFeatures: ['wallpaper', 'launcher', 'wallpaper'],
    notes: 'Tested on hardware.',
  });

  assert.equal(
    new TextDecoder().decode(bytes),
    '["lamina-compatibility-report-v1","theme-123","Google","Pixel 9","Android 15","Google Pixel / AOSP","google/pixel/pixel:15/build:user/release-keys","35","NONE","PASSED","[\\"launcher\\",\\"wallpaper\\"]","Tested on hardware."]'
  );
});
