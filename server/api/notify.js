const { initializeApp, getApps, cert } = require('firebase-admin/app')
const { getAuth } = require('firebase-admin/auth')
const { getFirestore } = require('firebase-admin/firestore')
const { getMessaging } = require('firebase-admin/messaging')

module.exports = async (req, res) => {
  if (req.method !== 'POST') return res.status(405).end()
  const bearer = /^Bearer (\S+)$/.exec(req.headers.authorization || '')
  if (!bearer) return res.status(401).end()
  const { chatId, receiverId } = req.body || {}
  const valid = id => typeof id === 'string' && /^[\w-]{1,257}$/.test(id)
  if (!valid(chatId) || !valid(receiverId)) return res.status(400).end()
  try {
    if (!getApps().length) initializeApp({
      credential: cert(JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT))
    })
    const identity = await getAuth().verifyIdToken(bearer[1]).catch(() => null)
    if (!identity) return res.status(401).end()
    const sender = identity.uid
    const db = getFirestore()
    const chat = await db.collection('chats').doc(chatId).get()
    const members = chat.get('participants')
    if (!Array.isArray(members) || members.length !== 2 || sender === receiverId ||
        !members.includes(sender) || !members.includes(receiverId) ||
        chatId !== [sender, receiverId].sort().join('_') ||
        chat.get('lastSenderId') !== sender) return res.status(403).end()
    const [from, to] = await Promise.all([sender, receiverId].map(id =>
      db.collection('users').doc(id).get()))
    const token = to.get('fcmToken')
    if (token) await getMessaging().send({
      token,
      notification: { title: from.get('name') || 'Kazi Link Singida', body: 'New message' },
      data: { chatId, receiverId },
      android: { priority: 'high', notification: { tag: chatId } }
    })
    return res.status(204).end()
  } catch {
    return res.status(503).end()
  }
}
