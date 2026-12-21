const assert = require('node:assert/strict')
const test = require('node:test')
const vm = require('node:vm')
const fs = require('node:fs')

test('notification authorization and payload', async () => {
  const sent = []
  const docs = {
    a_b: {participants:['a','b'],lastSenderId:'a'},
    a: {name:'Employer'},
    b: {fcmToken:'fixture'}
  }
  const admin = {
    getApps: () => [{}],
    getAuth: () => ({verifyIdToken: async uid => {
      if (uid === 'invalid') throw Error()
      return {uid}
    }}),
    getFirestore: () => ({collection: () => ({doc: id => ({
      get: async () => ({get: key => docs[id]?.[key]})
    })})}),
    getMessaging: () => ({send: async payload => sent.push(payload)})
  }
  const context = {module:{},require: () => admin}
  vm.runInNewContext(fs.readFileSync('server/api/notify.js','utf8'),context)
  const invoke = (uid, receiverId, method = 'POST') =>
    context.module.exports({method,headers:{authorization:'Bearer '+uid},
      body:{chatId:'a_b',receiverId}}, {status: code => ({end: () => code})})
  assert.equal(await invoke('a','b','GET'),405)
  assert.equal(await invoke('invalid','b'),401)
  assert.equal(await invoke('c','b'),403)
  assert.equal(await invoke('a','a'),403)
  assert.equal(await invoke('a','c'),403)
  assert.equal(await invoke('a','b'),204)
  assert.equal(sent.length,1)
  assert.equal(sent[0].notification.body,'New message')
  assert.equal(sent[0].notification.title,'Employer')
  assert.equal(sent[0].data.chatId,'a_b')
})
