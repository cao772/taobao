import fs from "node:fs";
import {fileURLToPath} from "node:url";
process.chdir(fileURLToPath(new URL("..", import.meta.url)));
const read=f=>fs.readFileSync(f,"utf8");
const html=read("ui/shell.html").replace("/*CSS*/",()=>read("ui/style.css")).replace("/*PARSER*/",()=>read("logic/parser.js")).replace("/*APP*/",()=>read("ui/main.js").replace("/*AUTO*/",()=>read("ui/auto.js")));
fs.mkdirSync("app/src/main/assets",{recursive:true});
fs.writeFileSync("app/src/main/assets/index.html",html);
