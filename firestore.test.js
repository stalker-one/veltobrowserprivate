import { describe, it, before, after, beforeEach } from 'node:test';
import { readFileSync } from 'node:fs';
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, updateDoc, deleteDoc, serverTimestamp } from 'firebase/firestore';

const PROJECT_ID = 'gen-lang-client-0724859608';
const DATABASE_ID = 'ai-studio-android-veltobro-4b0ac021-f822-423e-8d44-c78731216921';
const RULES = readFileSync('firestore.rules', 'utf8');

let testEnv;

describe('Velto-Browser Firestore Security Rules', () => {
  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host: '127.0.0.1',
        port: 8085,
        rules: RULES
      }
    });
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  after(async () => {
    await testEnv.cleanup();
  });

  function ownerDb(uid = 'alice') {
    return testEnv.authenticatedContext(uid).firestore(DATABASE_ID);
  }

  function unauthDb() {
    return testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  }

  function validProfile(uid) {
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
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    };
  }

  it('denies unauthenticated access to user profiles and subcollections', async () => {
    await assertFails(getDoc(doc(unauthDb(), 'users/alice')));
    await assertFails(setDoc(doc(unauthDb(), 'users/alice'), validProfile('alice')));
    await assertFails(getDoc(doc(unauthDb(), 'users/alice/bookmarks/bm_1')));
  });

  it('allows owner to create and update their own profile while blocking cross-user access', async () => {
    await assertSucceeds(setDoc(doc(ownerDb('alice'), 'users/alice'), validProfile('alice')));
    await assertSucceeds(updateDoc(doc(ownerDb('alice'), 'users/alice'), {
      themeStyle: 'EMERALD_CYBER',
      updatedAt: serverTimestamp()
    }));
    await assertFails(getDoc(doc(ownerDb('bob'), 'users/alice')));
    await assertFails(setDoc(doc(ownerDb('bob'), 'users/alice'), validProfile('alice')));
  });

  it('validates speed dial, bookmarks, and marketplace extensions', async () => {
    const db = ownerDb('alice');
    await assertSucceeds(setDoc(doc(db, 'users/alice/speedDial/sd_yt'), {
      title: 'YouTube',
      url: 'https://m.youtube.com',
      badge: 'YT',
      colorIndex: 6,
      sortOrder: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    }));

    await assertSucceeds(setDoc(doc(db, 'users/alice/extensions/ext_youtube_adblock'), {
      name: 'YouTube Ad & SponsorBlock Total',
      version: '3.2.0',
      description: 'Blocks YouTube ads and skips sponsor segments.',
      capabilitySummary: 'YouTube ad & sponsor shield',
      category: 'Ad & Sponsor Block',
      accentIndex: 6,
      enabled: true,
      builtIn: false,
      scriptKey: 'youtube_total_adblock',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    }));

    await assertSucceeds(updateDoc(doc(db, 'users/alice/extensions/ext_youtube_adblock'), {
      enabled: false,
      updatedAt: serverTimestamp()
    }));

    await assertSucceeds(deleteDoc(doc(db, 'users/alice/extensions/ext_youtube_adblock')));
  });

  it('protects built-in extensions from deletion and rejects arbitrary extra fields', async () => {
    const db = ownerDb('alice');
    await assertSucceeds(setDoc(doc(db, 'users/alice/extensions/ext_adblock'), {
      name: 'Velto Shield',
      version: '2.1.0',
      description: 'Built-in shield',
      capabilitySummary: 'Network filter',
      category: 'Privacy',
      accentIndex: 3,
      enabled: true,
      builtIn: true,
      scriptKey: 'velto_adblock',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    }));
    await assertFails(deleteDoc(doc(db, 'users/alice/extensions/ext_adblock')));
    await assertFails(setDoc(doc(db, 'users/alice/bookmarks/bm_bad'), {
      title: 'Bad',
      url: 'https://example.com',
      folder: 'Bar',
      createdAtLabel: 'Now',
      extraAdminField: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    }));
  });
});
