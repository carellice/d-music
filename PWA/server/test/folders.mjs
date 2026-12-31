// Main folders with their subfolders inside. Run: node PWA/server/test/folders.mjs
import assert from 'node:assert/strict'
import { buildLibrary, ownTracks, withSubfolders } from '../../shared/library.ts'

let id = 0
const song = (path) => ({ id: ++id, title: path, artist: 'A', album: 'B', albumId: 1, durationMs: 60000, number: 0, path, auto: false })
const folders = (...paths) => buildLibrary(paths.map(song), [], []).folders
const titles = (list) => list.map((f) => f.title)

// Only the main folders, the subfolders are inside, and their songs come after the folder's own.
const tree = folders('/Rock/Queen/CD2/b.mp3', '/Rock/Queen/a10.mp3', '/Rock/Queen/a2.mp3', '/Rock/z.mp3', '/Jazz/c.mp3')
assert.deepEqual(titles(tree), ['Jazz', 'Rock'])
const rock = tree[1]
assert.deepEqual(titles(rock.folders), ['Queen'])
assert.deepEqual(rock.tracks.map((t) => t.path), ['/Rock/z.mp3', '/Rock/Queen/a2.mp3', '/Rock/Queen/a10.mp3', '/Rock/Queen/CD2/b.mp3'])
assert.deepEqual(ownTracks(rock).map((t) => t.path), ['/Rock/z.mp3'])
assert.deepEqual(titles(withSubfolders(rock)), ['Rock', 'Queen', 'CD2'])

// Everything in «Musica»: the main folders are the ones in there, unless it has songs of its own.
assert.deepEqual(titles(folders('/Musica/Rock/a.mp3', '/Musica/Jazz/b.mp3')), ['Jazz', 'Rock'])
assert.deepEqual(titles(folders('/Musica/Rock/a.mp3', '/Musica/b.mp3')), ['Musica'])

// Songs outside every folder keep their place next to the folders.
assert.deepEqual(titles(folders('/a.mp3', '/Rock/b.mp3')), ['Rock', 'Senza cartella'])
assert.deepEqual(titles(folders('/a.mp3')), ['Senza cartella'])
assert.deepEqual(folders(), [])

assert.deepEqual(titles(folders('/M/Disco 10/a.mp3', '/M/Disco 2/b.mp3')), ['Disco 2', 'Disco 10'])
console.log('folders ok')
