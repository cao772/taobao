#!/usr/bin/env node
'use strict';

const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const readline = require('node:readline');

const names = ['淘宝闪购', '美团外卖'];
const limit = 32 * 1024 * 1024;
const valid = n => Number.isSafeInteger(n) && n >= 0 && n <= 999999;
const yuan = cents => '¥' + (cents / 100).toFixed(2);

class Stop extends Error {}

function amount(s) {
  const match = /^(\d{1,4})(?:[.．](\d{1,2}))?$/.exec(s);
  return match ? Number(match[1]) * 100 + Number((match[2] || '').padEnd(2, '0')) : null;
}

function capture(file) {
  if (file) {
    try {
      const stat = fs.statSync(file);
      if (stat.isFile() && stat.size > 0 && stat.size <= limit) return fs.readFileSync(file);
    } catch (_) {}
    throw new Stop('图片无法读取。请使用 32 MB 以内的本地截图。');
  }
  const { HOME, PATH, LANG } = process.env;
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT || path.join(HOME || '', 'Library/Android/sdk');
  const sdkAdb = path.join(sdk, 'platform-tools/adb');
  const adb = path.isAbsolute(sdk) && fs.existsSync(sdkAdb) ? sdkAdb : 'adb';
  const res = spawnSync(adb, ['-d', 'exec-out', 'screencap', '-p'], {
    env: { HOME, PATH, LANG }, timeout: 20000, maxBuffer: limit
  });
  if (res.error?.code === 'ENOENT') throw new Stop('找不到 adb。请检查 Android SDK Platform-Tools 或改用两张本地截图。');
  if (res.status !== 0 || res.stdout?.[0] !== 137) {
    throw new Stop('未取得截图。请只连接一台已授权 USB 调试的安卓设备，确认手机已解锁且允许截屏。');
  }
  return res.stdout;
}

function readShot(file, parseShot) {
  let pixels;
  try {
    pixels = capture(file);
  } catch (error) {
    if (file || !(error instanceof Stop)) throw error;
    console.log(error.message);
    return {};
  }
  try {
    const res = spawnSync('/usr/bin/xcrun', ['swift', path.join(__dirname, 'recognize.swift')], {
      env: { ...process.env, MEALMATE_PIPE: '1' }, input: pixels, timeout: 90000, maxBuffer: 1024 * 1024
    });
    if (res.status !== 0) {
      console.log('本机识别失败，请检查 Swift 工具和图片，或手动输入实付金额。');
      return {};
    }
    try {
      const parsed = parseShot(res.stdout.toString('utf8'));
      return { platform: parsed.platform, cents: parsed.cents, candidates: parsed.candidates };
    } finally {
      res.stdout.fill(0);
    }
  } finally {
    pixels.fill(0);
  }
}

async function compare(files, ask, shot, print = console.log) {
  const prices = [];
  async function requireYes(prompt) {
    if ((await ask(prompt + '  输入 y 确认，其他键取消 › ')).toLowerCase() !== 'y') {
      throw new Stop('已取消，不作推荐。');
    }
  }
  for (const [index, name] of names.entries()) {
    if (!files.length) {
      const reply = await ask('\n请停在' + name + '确认订单页，让应付总额可见。按回车截取当前屏幕，其他键取消 › ');
      if (reply !== '') throw new Stop('已取消截屏。');
    }
    print('正在本机识别' + name + '…');
    const data = shot(files[index]) || {};
    if (names[data.platform] && data.platform !== index) {
      await requireYes('识别到其他平台。请重新看图，确认这张确实来自' + name + '。');
    }
    const options = [...new Set([data.cents, ...(data.candidates || [])].filter(valid))].slice(0, 5);
    print(options.length ? '候选金额  ' + options.map((c, i) => '#' + (i + 1) + ' ' + yuan(c)).join('    ') : '未找到可信的金额，请按结算页输入。');
    while (true) {
      const s = await ask(name + '实付' + (options.length ? '，输入编号（如 #1）或金额' : '，输入金额') + '（元，q 退出）› ');
      const selected = /^#[1-5]$/.test(s) ? options[Number(s[1]) - 1] : amount(s);
      if (valid(selected)) {
        prices.push(selected);
        break;
      }
      print('请核对输入。金额最多两位小数，编号须带 #。');
    }
  }
  await requireYes('\n已核对同一分店、餐品、规格与份数、配送地址和送达时段，且两张报价取自同一时段？');
  const [tb, mt] = prices;
  await requireYes('淘宝闪购 ' + yuan(tb) + '  ·  美团外卖 ' + yuan(mt) + '，均为已含包装配送、扣除优惠后的应付总额？');
  let totals = [tb, mt];
  const extra = await ask('如有为本单额外购买、未计入实付的券，请依次输入淘宝和美团的费用（如 0 2），没有就回车 › ');
  if (extra) {
    const amounts = extra.split(/\s+/).map(amount);
    if (amounts.length !== 2 || !amounts.every(valid)) throw new Stop('买券费用需填写两个金额，请重新核对。');
    totals = prices.map((v,i)=>v + amounts[i]);
    print('含额外买券费  淘宝闪购 ' + yuan(totals[0]) + '  ·  美团外卖 ' + yuan(totals[1]));
  }
  const [a, b] = totals;
  print(a === b ? '两边应付相同。' : names[a < b ? 0 : 1] + '更省，少付 ' + yuan(Math.abs(a - b)) + '。');
  print('本次只比较这两笔报价，付款前请复核。');
}

async function main() {
  const files = process.argv.slice(2);
  if (![0, 2].includes(files.length)) throw new Stop('用法  node compare.js  或  node compare.js 淘宝截图.png 美团截图.png');
  if (process.platform !== 'darwin') throw new Stop('此工具需在 Mac 上运行。');
  if (!process.stdin.isTTY || !process.stdout.isTTY) throw new Stop('请在终端手动操作。');
  require('../logic/parser.js');
  if (typeof globalThis.parseShot !== 'function') throw new Stop('缺少共用解析器，请保留原项目目录。');
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  rl.on('SIGINT', () => rl.close());
  const ask = prompt => new Promise((resolve, reject) => {
    const closed = () => reject(new Stop('已退出。'));
    rl.once('close', closed);
    rl.question(prompt, text => {
      rl.off('close', closed);
      const v = text.trim();
      if (v.toLowerCase() === 'q') reject(new Stop('已退出。'));
      else resolve(v);
    });
  });
  try {
    console.log('本机比价  ·  不保存截图，不下单。请按结算页核对候选金额，随时输入 q 退出。');
    await compare(files, ask, file => readShot(file, globalThis.parseShot));
  } finally {
    rl.close();
  }
}

if (require.main === module) main().catch(error => {
  console.error(error instanceof Stop ? error.message : '运行失败，请确认项目完整并检查本机运行环境。');
  process.exitCode = 1;
});
module.exports = { amount, compare };
