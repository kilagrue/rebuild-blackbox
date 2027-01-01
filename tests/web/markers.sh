#!/bin/sh
set -eu
src=top.rebuild.blackbox-tester/src/main/java/top/rebuild/blackbox_tester/MainActivity.java
tmp=$(mktemp -d)
{
echo 'class Markers {'
sed -n '/static String markerScript/,/private static final String SESSION/p' "$src"
echo 'public static void main(String[] args) {
for(String slot : new String[]{"A","B","clear"}) {
System.out.println(markerScript(slot,true));
System.out.println(markerScript(slot,false));
}
}}'
} > "$tmp/Markers.java"
javac -encoding UTF-8 "$tmp/Markers.java"
java -cp "$tmp" Markers > "$tmp/first"
java -cp "$tmp" Markers > "$tmp/second"
node - "$tmp" <<'JS'
const assert = require('assert').strict
const read = name => require('fs').readFileSync(process.argv[2]+'/'+name,'utf8').trim().split('\n')
const first=read('first'), second=read('second')
const document={title:'BBTest'}
function store() {
    const m = new Map()
    return {getItem:k=>m.get(k)??null,setItem:(k,v)=>m.set(k,v),removeItem:k=>m.delete(k)}
}
const run=(localStorage,script)=>eval(script)
const a=store(), b=store()
assert.match(run(a,first[1]),/缺少/)
assert.equal(run(a,first[0]),'ok')
assert.match(run(a,first[1]),/重启/)
assert.match(run(a,second[2]),/不同用户/)
assert.match(run(a,second[3]),/不同用户/)
assert.equal(run(b,first[2]),'ok')
assert.equal(run(a,second[1]),'ok')
assert.equal(run(b,second[3]),'ok')
assert.equal(run(a,second[5]),'ok')
assert.match(run(a,second[1]),/缺少/)
assert.equal(run(b,second[3]),'ok')
console.log('Web marker tests passed')
JS
