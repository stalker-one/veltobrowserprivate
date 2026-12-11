const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} = require('@firebase/rules-unit-testing');
const { describe, it, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

const PROJECT_ID = 'gen-lang-client-0724859608';
const DATABASE_ID = 'ai-studio-android-veltobro-4b0ac021-f822-423e-8d44-c78731216921';
const RULES = fs.readFileSync('firestore.rules', 'utf8');

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

describe('Velto-Browser Firestore Security Rules', () => {
  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host: emulatorHost,
        port: emulatorPort,
        rules: RULES
      }
    });
  });

  beforeEach(async () => {
    if (testEnv) {
      await testEnv.clearFirestore();
    }
  });

  after(async () => {
    if (testEnv) {
      await testEnv.cleanup();
    }
  });

  function ownerDb(uid = 'alice') {
    return testEnv.authenticatedContext(uid).firestore(DATABASE_ID);
  }

  function unauthDb() {
    return testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  }

  function validProfile(uid) {
    const now = pastDate(5000);
    return {
      userId: uid,
      displayName: 'Alice Browser',
      email: 'alice@example.com',
      darkMode: false,
      showBookmarksBar: true,
      zoomPercent: 100,
      bottomAddressBar: false,
      desktopSite: false,
      adBlockerEnabled: true,
      trackerShieldEnabled: true,
      httpsOnlyEnabled: true,
      searchEngine: 'GOOGLE',
      wallpaperIndex: 0,
      themeStyle: 'VELTO_OCEAN',
      fontStyle: 'INTER_MODERN',
      cornerStyle: 'ROUNDED',
      totalTrackersBlocked: 0,
      createdAt: now,
      updatedAt: now
    };
  }

  it('denies unauthenticated access to user profiles and subcollections', async () => {
    await assertFails(unauthDb().doc('users/alice').get());
    await assertFails(unauthDb().doc('users/alice').set(validProfile('alice')));
    await assertFails(unauthDb().doc('users/alice/bookmarks/bm_1').get());
    await assertFails(unauthDb().doc('users/alice/passwords/pw_1').get());
    await assertFails(unauthDb().doc('users/alice/shieldStats/summary').get());
  });

  it('allows owner to create and update their own profile while blocking cross-user access', async () => {
    await assertSucceeds(ownerDb('alice').doc('users/alice').set(validProfile('alice')));
    await assertSucceeds(ownerDb('alice').doc('users/alice').update({
      themeStyle: 'EMERALD_CYBER',
      updatedAt: pastDate(1000)
    }));
    await assertFails(ownerDb('alice').doc('users/alice').update({
      createdAt: pastDate(100),
      updatedAt: pastDate(100)
    }));
    await assertFails(ownerDb('bob').doc('users/alice').get());
    await assertFails(ownerDb('bob').doc('users/alice').set(validProfile('alice')));
  });

  it('validates speed dial, bookmarks, history, and marketplace extensions', async () => {
    const db = ownerDb('alice');
    const created = pastDate(5000);

    await assertSucceeds(db.doc('users/alice/speedDial/sd_yt').set({
      title: 'YouTube',
      url: 'https://m.youtube.com',
      badge: 'YT',
      colorIndex: 6,
      sortOrder: 0,
      createdAt: created,
      updatedAt: created
    }));

    await assertSucceeds(db.doc('users/alice/bookmarks/bm_1').set({
      title: 'GitHub',
      url: 'https://github.com',
      folder: 'Bar',
      createdAtLabel: 'Today',
      createdAt: created,
      updatedAt: created
    }));

    await assertSucceeds(db.doc('users/alice/history/hist_1').set({
      title: 'Example',
      url: 'https://example.com',
      timeLabel: '10:15 AM',
      groupName: 'TODAY',
      visitedAtMs: Date.now() - 1000,
      domain: 'example.com',
      createdAt: created,
      updatedAt: created
    }));
    await assertSucceeds(db.doc('users/alice/history/hist_2').set({
      title: 'Yesterday Visit',
      url: 'https://developer.android.com',
      timeLabel: 'Yesterday, 4:00 PM',
      groupName: 'YESTERDAY',
      visitedAtMs: Date.now() - 86400000,
      domain: 'developer.android.com',
      createdAt: created,
      updatedAt: created
    }));
    await assertFails(db.doc('users/alice/history/hist_bad_group').set({
      title: 'Bad Group',
      url: 'https://example.com',
      timeLabel: 'Now',
      groupName: 'INVALID_GROUP',
      createdAt: created,
      updatedAt: created
    }));
    await assertFails(db.doc('users/alice/history/hist_bad_ts').set({
      title: 'Bad Ts',
      url: 'https://example.com',
      timeLabel: 'Now',
      groupName: 'TODAY',
      visitedAtMs: -10,
      createdAt: created,
      updatedAt: created
    }));
    await assertFails(db.doc('users/alice/history/hist_1').update({
      title: 'Mutated',
      updatedAt: pastDate(1000)
    }));

    await assertSucceeds(db.doc('users/alice/extensions/ext_youtube_adblock').set({
      name: 'YouTube Ad & SponsorBlock Total',
      version: '3.2.0',
      description: 'Blocks YouTube ads and skips sponsor segments.',
      capabilitySummary: 'YouTube ad & sponsor shield',
      category: 'Ad & Sponsor Block',
      accentIndex: 6,
      enabled: true,
      builtIn: false,
      scriptKey: 'youtube_total_adblock',
      createdAt: created,
      updatedAt: created
    }));

    await assertSucceeds(db.doc('users/alice/extensions/ext_youtube_adblock').update({
      enabled: false,
      updatedAt: pastDate(1000)
    }));

    await assertSucceeds(db.doc('users/alice/extensions/ext_youtube_adblock').delete());
  });

  it('protects built-in extensions from deletion and rejects arbitrary extra fields', async () => {
    const db = ownerDb('alice');
    const created = pastDate(5000);
    await assertSucceeds(db.doc('users/alice/extensions/ext_adblock').set({
      name: 'Velto Shield',
      version: '2.1.0',
      description: 'Built-in shield',
      capabilitySummary: 'Network filter',
      category: 'Privacy',
      accentIndex: 3,
      enabled: true,
      builtIn: true,
      scriptKey: 'velto_adblock',
      createdAt: created,
      updatedAt: created
    }));
    await assertFails(db.doc('users/alice/extensions/ext_adblock').delete());
    await assertFails(db.doc('users/alice/bookmarks/bm_bad').set({
      title: 'Bad',
      url: 'https://example.com',
      folder: 'Bar',
      createdAtLabel: 'Now',
      extraAdminField: true,
      createdAt: created,
      updatedAt: created
    }));
  });

  it('validates desktopConfig, shieldStats, encrypted passwords, downloads, and custom extensions', async () => {
    const aliceDb = ownerDb('alice');
    const bobDb = ownerDb('bob');
    const created = pastDate(5000);

    await assertSucceeds(aliceDb.doc('users/alice/desktopConfig/windows').set({
      themeId: 'aurora',
      uiLayoutId: 'crystal',
      accentPreset: 'violet',
      customWallpaperFile: '',
      wallpaperBlurPx: 14,
      wallpaperDimPercent: 35,
      sidebarExpanded: false,
      youTubeAdBlockEnabled: true,
      customProxyAddress: '',
      createdAt: created,
      updatedAt: created
    }));
    await assertSucceeds(aliceDb.doc('users/alice/desktopConfig/windows').update({
      themeId: 'ocean',
      wallpaperBlurPx: 8,
      updatedAt: pastDate(1000)
    }));
    await assertFails(aliceDb.doc('users/alice/desktopConfig/windows').update({
      wallpaperBlurPx: 99,
      updatedAt: pastDate(1000)
    }));
    await assertFails(aliceDb.doc('users/alice/desktopConfig/windows').update({
      createdAt: pastDate(100),
      updatedAt: pastDate(100)
    }));
    await assertFails(bobDb.doc('users/alice/desktopConfig/windows').get());

    await assertSucceeds(aliceDb.doc('users/alice/shieldStats/summary').set({
      adsBlocked: 14,
      youtubeAdsBlocked: 3,
      trackersBlocked: 21,
      totalBlocked: 38,
      savedBytes: 3038000,
      topDomainsJson: '[{"domain":"doubleclick.net","count":14,"category":"Ad","savedBytes":1190000}]',
      createdAt: created,
      updatedAt: created
    }));
    await assertSucceeds(aliceDb.doc('users/alice/shieldStats/summary').update({
      adsBlocked: 15,
      totalBlocked: 39,
      savedBytes: 3123000,
      updatedAt: pastDate(1000)
    }));
    await assertFails(aliceDb.doc('users/alice/shieldStats/summary').update({
      savedBytes: -5,
      updatedAt: pastDate(1000)
    }));
    await assertFails(unauthDb().doc('users/alice/shieldStats/summary').set({
      adsBlocked: 1,
      youtubeAdsBlocked: 0,
      trackersBlocked: 0,
      totalBlocked: 1,
      savedBytes: 85000,
      topDomainsJson: '[]',
      createdAt: created,
      updatedAt: created
    }));

    await assertSucceeds(aliceDb.doc('users/alice/passwords/pw_github').set({
      siteName: 'GitHub',
      siteUrl: 'https://github.com',
      username: 'alice@example.com',
      encryptedPassword: 'v1:AAAA',
      notes: '',
      updatedAtLabel: '2026-12-10 12:00',
      createdAt: created,
      updatedAt: created
    }));
    await assertSucceeds(aliceDb.doc('users/alice/passwords/pw_github').update({
      username: 'alice_new@example.com',
      encryptedPassword: 'v1:BBBB',
      updatedAt: pastDate(1000)
    }));
    await assertFails(aliceDb.doc('users/alice/passwords/pw_bad').set({
      siteName: 'Bad',
      siteUrl: 'https://bad.com',
      username: 'alice',
      encryptedPassword: '',
      notes: '',
      updatedAtLabel: 'Now',
      createdAt: created,
      updatedAt: created
    }));
    await assertFails(bobDb.doc('users/alice/passwords/pw_github').get());

    await assertSucceeds(aliceDb.doc('users/alice/downloads/dl_1').set({
      fileName: 'installer.exe',
      url: 'https://example.com/installer.exe',
      totalBytes: 1024000,
      downloadedBytes: 1024000,
      status: 'Completed',
      speedLabel: '12.4 MB/s',
      createdAt: created,
      updatedAt: created
    }));
    await assertSucceeds(aliceDb.doc('users/alice/downloads/dl_1').delete());

    await assertSucceeds(aliceDb.doc('users/alice/extensions/ext_custom_1').set({
      name: 'Custom Helper',
      version: '1.0.0',
      description: 'User script',
      capabilitySummary: 'Site enhancement',
      category: 'User Script',
      accentIndex: 2,
      enabled: true,
      builtIn: false,
      scriptKey: 'custom_1',
      urlPattern: '*://*.example.com/*',
      customJs: 'console.log("ok");',
      customCss: 'body { color: inherit; }',
      sourceLabel: 'User Custom',
      createdAt: created,
      updatedAt: created
    }));

    // Verify subcollection list queries succeed for owner and fail for non-owner
    await assertSucceeds(aliceDb.collection('users/alice/passwords').get());
    await assertFails(bobDb.collection('users/alice/passwords').get());
  });
});
