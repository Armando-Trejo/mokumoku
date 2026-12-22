// Run from a folder with firebase-tools, firebase and @firebase/rules-unit-testing installed:
//   firebase emulators:exec --only firestore --project demo-mokumoku "node --test firestore.test.mjs"
import { readFileSync } from 'node:fs'
import { after, before, beforeEach, test } from 'node:test'
import { assertFails as no, assertSucceeds as yes, initializeTestEnvironment } from '@firebase/rules-unit-testing'
import { arrayRemove, arrayUnion, collection, deleteDoc, doc, getDoc, getDocs, limit, orderBy, query, setDoc, updateDoc } from 'firebase/firestore'

let env, ana, beto, caro, guest
before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-mokumoku',
    firestore: { rules: readFileSync(process.env.RULES ?? '../firestore.rules', 'utf8') },
  })
  ana = env.authenticatedContext('ana').firestore()
  beto = env.authenticatedContext('beto').firestore()
  caro = env.authenticatedContext('caro').firestore()
  guest = env.unauthenticatedContext().firestore()
})
after(() => env.cleanup())
beforeEach(() => env.clearFirestore())

const now = () => Date.now()
const post = (uid, more = {}) => ({
  uid, author: uid, canonicalId: 'w1', title: 'Obra', coverUrl: null, source: '1', url: '/manga/1', day: 20000,
  rating: 4.5, reread: false, review: 'Muy buena', spoiler: false, panelUrl: null, updatedAt: now(), ...more,
})
const comment = (uid, more = {}) => ({ uid, author: uid, text: 'Hola', createdAt: now(), ...more })

test('posts: public to read, only written as oneself', async () => {
  await yes(setDoc(doc(ana, 'feed/p1'), post('ana'), { merge: true }))
  await yes(getDocs(query(collection(guest, 'feed'), orderBy('updatedAt', 'desc'), limit(40))))
  await no(setDoc(doc(beto, 'feed/p2'), post('ana')))
  await no(setDoc(doc(beto, 'feed/p1'), post('beto'), { merge: true }))
  await no(setDoc(doc(guest, 'feed/p3'), post('ana')))
  await no(setDoc(doc(ana, 'feed/p4'), post('ana', { likedBy: ['x', 'y'] })))
  await no(setDoc(doc(ana, 'feed/p5'), post('ana', { rating: 4.7 })))
  await no(setDoc(doc(ana, 'feed/p6'), post('ana', { updatedAt: now() + 9e9 })))
  await no(deleteDoc(doc(beto, 'feed/p1')))
  await yes(deleteDoc(doc(ana, 'feed/p1')))
})

test('likes: only the own one, and they survive an edit', async () => {
  await yes(setDoc(doc(ana, 'feed/p1'), post('ana'), { merge: true }))
  await yes(updateDoc(doc(beto, 'feed/p1'), { likedBy: arrayUnion('beto') }))
  await no(updateDoc(doc(beto, 'feed/p1'), { likedBy: arrayUnion('caro') }))
  await yes(updateDoc(doc(caro, 'feed/p1'), { likedBy: arrayUnion('caro') }))
  await no(updateDoc(doc(beto, 'feed/p1'), { likedBy: arrayRemove('caro') }))
  await no(updateDoc(doc(beto, 'feed/p1'), { likedBy: arrayUnion('beto'), review: 'otra' }))
  await no(updateDoc(doc(guest, 'feed/p1'), { likedBy: arrayUnion('x') }))
  await yes(setDoc(doc(ana, 'feed/p1'), post('ana', { review: 'Editada' }), { merge: true }))
  const saved = (await getDoc(doc(ana, 'feed/p1'))).data()
  if (saved.likedBy.length !== 2 || saved.review !== 'Editada') throw new Error(JSON.stringify(saved))
  await yes(updateDoc(doc(beto, 'feed/p1'), { likedBy: arrayRemove('beto') }))
})

test('comments and replies on posts and chapters', async () => {
  await yes(setDoc(doc(ana, 'feed/p1'), post('ana')))
  for (const path of ['feed/p1/comments', 'manga/w1/chapters/12.5/comments']) {
    await yes(setDoc(doc(beto, `${path}/c1`), comment('beto')))
    await yes(setDoc(doc(caro, `${path}/c2`), comment('caro', { replyTo: 'c1', replyName: 'beto' })))
    await yes(getDocs(collection(guest, path)))
    await yes(updateDoc(doc(caro, `${path}/c1`), { likedBy: arrayUnion('caro') }))
    await no(updateDoc(doc(caro, `${path}/c1`), { text: 'cambiado' }))
    await no(setDoc(doc(caro, `${path}/c3`), comment('beto')))
    await no(setDoc(doc(caro, `${path}/c3`), comment('caro', { text: '' })))
    await no(setDoc(doc(caro, `${path}/c3`), comment('caro', { likedBy: ['caro'] })))
    await no(deleteDoc(doc(caro, `${path}/c1`)))
    await yes(deleteDoc(doc(caro, `${path}/c2`)))
  }
  // The author of a post can clean up under it; nobody else can.
  await yes(deleteDoc(doc(ana, 'feed/p1/comments/c1')))
  await no(deleteDoc(doc(ana, 'manga/w1/chapters/12.5/comments/c1')))
})

test('usernames belong to one person', async () => {
  const profile = (handle) => ({ name: 'Ana', nameKey: 'ana', handle, bio: '', updatedAt: now() })
  await yes(setDoc(doc(ana, 'users/ana'), profile('')))
  await no(setDoc(doc(ana, 'users/ana'), profile('ana')))
  await yes(setDoc(doc(ana, 'handles/ana'), { uid: 'ana' }))
  await yes(setDoc(doc(ana, 'users/ana'), profile('ana')))
  await no(setDoc(doc(beto, 'handles/ana'), { uid: 'beto' }))
  await no(setDoc(doc(beto, 'users/beto'), profile('ana')))
  await no(setDoc(doc(beto, 'handles/B!'), { uid: 'beto' }))
  await no(deleteDoc(doc(beto, 'handles/ana')))
  await no(setDoc(doc(beto, 'users/ana'), profile('')))
  await no(setDoc(doc(ana, 'users/ana'), { ...profile('ana'), email: 'a@b.c' }))
  await yes(deleteDoc(doc(ana, 'handles/ana')))
})

test('followers, inbox and blocking', async () => {
  const notice = (from, more = {}) => ({ type: 'follow', from, name: from, text: '', postId: '', work: null, createdAt: now(), ...more })
  await yes(setDoc(doc(beto, 'users/beto/following/ana'), { name: 'Ana', since: now() }))
  await yes(setDoc(doc(beto, 'users/ana/followers/beto'), { name: 'Beto', since: now() }))
  await no(setDoc(doc(beto, 'users/ana/followers/caro'), { name: 'Caro', since: now() }))
  await yes(setDoc(doc(beto, 'users/ana/inbox/beto_follow'), notice('beto')))
  await yes(setDoc(doc(beto, 'users/ana/inbox/beto_follow'), notice('beto')))
  await no(setDoc(doc(beto, 'users/ana/inbox/caro_follow'), notice('caro')))
  await no(setDoc(doc(caro, 'users/ana/inbox/beto_follow'), notice('caro')))
  await no(setDoc(doc(beto, 'users/ana/inbox/beto_x'), notice('beto', { type: 'ad' })))
  await no(getDocs(collection(beto, 'users/ana/inbox')))
  await yes(getDocs(query(collection(ana, 'users/ana/inbox'), orderBy('createdAt', 'desc'), limit(40))))
  await yes(setDoc(doc(ana, 'users/ana/blocked/beto'), { name: 'Beto', since: now() }))
  await no(getDoc(doc(beto, 'users/ana/blocked/beto')))
  await yes(deleteDoc(doc(ana, 'users/ana/followers/beto')))
  await no(setDoc(doc(beto, 'users/ana/followers/beto'), { name: 'Beto', since: now() }))
  await no(setDoc(doc(beto, 'users/ana/inbox/beto_like'), notice('beto', { type: 'like' })))
})

test('reports can be sent and never read; the library stays private', async () => {
  await yes(setDoc(doc(ana, 'reports/r1'), { from: 'ana', author: 'beto', path: 'feed/p1', text: 'spam', createdAt: now() }))
  await no(getDoc(doc(ana, 'reports/r1')))
  await no(setDoc(doc(guest, 'reports/r2'), { from: 'x', author: 'beto', path: 'feed/p1', text: '', createdAt: now() }))
  await yes(setDoc(doc(ana, 'library/ana/entries/w1'), { title: 'x' }))
  await no(getDoc(doc(beto, 'library/ana/entries/w1')))
})
