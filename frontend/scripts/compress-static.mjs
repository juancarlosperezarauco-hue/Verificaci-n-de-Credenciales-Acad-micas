// Build-time compression only; no runtime dependency or private response caching.
import {readdir,readFile,writeFile,stat,utimes} from 'node:fs/promises';
import {join,resolve} from 'node:path';
import {gzipSync} from 'node:zlib';
import {fileURLToPath} from 'node:url';

export async function compressDirectory(root) {
  let files=0,originalBytes=0,gzipBytes=0;
  for(const entry of await readdir(root,{withFileTypes:true})) {
    const path=join(root,entry.name);
    if(entry.isDirectory()) {
      const nested=await compressDirectory(path);files+=nested.files;originalBytes+=nested.originalBytes;gzipBytes+=nested.gzipBytes;
    } else if(/\.(js|css)$/.test(entry.name)) {
      const content=await readFile(path);const zipped=gzipSync(content,{level:9});
      await writeFile(path+'.gz',zipped);const metadata=await stat(path);await utimes(path+'.gz',metadata.atime,metadata.mtime);
      files++;originalBytes+=content.length;gzipBytes+=zipped.length;
    }
  }
  return {files,originalBytes,gzipBytes};
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  console.log('Static gzip artifacts: '+JSON.stringify(await compressDirectory(resolve('dist/frontend/browser'))));
}
