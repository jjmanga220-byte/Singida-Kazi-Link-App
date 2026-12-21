import assert from 'node:assert/strict'
const root = 'http://127.0.0.1:8787/v1/projects/demo-singida/databases/(default)/documents'
const encode = obj => Buffer.from(JSON.stringify(obj)).toString('base64url')
const now = Math.floor(Date.now()/1000)
const token = uid => encode({alg:'none',typ:'JWT'})+'.'+encode({
  sub:uid, user_id:uid, aud:'demo-singida', iat:now, exp:now+3600,
  iss:'https://securetoken.google.com/demo-singida', firebase:{sign_in_provider:'password'}
})+'.'
const str = stringValue => ({stringValue})
const bool = booleanValue => ({booleanValue})
const num = integerValue => ({integerValue})
const map = fields => ({mapValue:{fields}})
const chat = 'chats/a_b'
const msg = chat+'/messages/one'
async function write(uid, path, fields, time, allowed=true) {
  const update = {name:root.split('/v1/')[1]+'/'+path, fields}
  const write = {update}
  if(time) write.updateTransforms = [{fieldPath:time,setToServerValue:'REQUEST_TIME'}]
  const result = await fetch(root+':commit',{method:'POST',headers:{
    Authorization:'Bearer '+token(uid),'Content-Type':'application/json'
  },body:JSON.stringify({writes:[write]})})
  assert.equal(result.status, allowed?200:403, path+' '+await result.text())
}
const base = {participants:{arrayValue:{values:[str('a'),str('b')]}},
  typing:map({a:bool(false)}),unread:map({a:num(0)})}
const profile = {name:str('John'),email:str('john@example.test'),online:bool(false)}
await write('a','users/a',profile)
await write('a','users/a',{...profile,accountType:str('Admin')},null,false)
await write('a','users/a',{...profile,accountType:str('Worker')})
await write('a','users/a',{...profile,accountType:str('Employer')})
await write('b','users/a',profile,null,false)
await write('a',chat,base)
await write('c',chat,base,null,false)
await write('a',chat,{...base,lastSenderId:str('a'),lastMessageType:str('text'),
  unread:map({a:num(0),b:num(1)})},'lastMessageTime')
const text = {type:str('text'),senderId:str('a'),deleted:bool(false),status:str('sent'),
  cipherText:str('A'.repeat(24)),iv:str('A'.repeat(16))}
await write('b',msg,text,'createdAt',false)
await write('a',msg,{...text,cipherText:str('A'.repeat(8025))},'createdAt',false)
await write('a',msg,text,'createdAt')
async function patch(uid,fields,allowed=true) {
  const query=Object.keys(fields).map(k=>'updateMask.fieldPaths='+k).join('&')
  const result = await fetch(root+'/'+msg+'?'+query,{method:'PATCH',headers:{
    Authorization:'Bearer '+token(uid),'Content-Type':'application/json'
  },body:JSON.stringify({fields})})
  assert.equal(result.status,allowed?200:403,await result.text())
}
async function edit(uid, allowed) {
  const update = {name:root.split('/v1/')[1]+'/'+msg,
    fields:{cipherText:str('B'.repeat(24)),iv:str('B'.repeat(16))}}
  const write = {update,updateMask:{fieldPaths:['cipherText','iv']},
    updateTransforms:[{fieldPath:'editedAt',setToServerValue:'REQUEST_TIME'}]}
  const result = await fetch(root+':commit',{method:'POST',headers:{
    Authorization:'Bearer '+token(uid),'Content-Type':'application/json'
  },body:JSON.stringify({writes:[write]})})
  assert.equal(result.status,allowed?200:403,await result.text())
}
await edit('b',false)
await edit('a',true)
await patch('a',{status:str('read')},false)
await patch('c',{status:str('read')},false)
await patch('b',{status:str('delivered')})
await patch('b',{status:str('read')})
await patch('b',{deleted:bool(true),cipherText:undefined,iv:undefined},false)
await patch('a',{deleted:bool(true),cipherText:undefined,iv:undefined})
console.log('Firestore checks passed')
