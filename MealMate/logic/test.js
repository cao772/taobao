// Run with "node test.js". All strings are synthetic fixtures, not real orders.
'use strict';
const assert = require('node:assert/strict');
require('./parser.js');
const parse = globalThis.parseShot;
let passed = 0;

function check(input, expected) {
  const result = parse(input);
  for (const [key, value] of Object.entries(expected)) {
    assert.deepEqual(result[key], value, JSON.stringify({input, key, result}));
  }
  assert.deepEqual(result.candidates, [...new Set(result.candidates)]);
  assert.ok(result.candidates.every(n => Number.isSafeInteger(n) && n >= 0));
  assert.ok(result.cents === null || result.candidates[0] === result.cents);
  assert.match(result.evidence, /^(?:实付|应付|支付金额|合计|券后|下单按钮|金额冲突)?$/);
  ++passed;
}

check('淘宝闪购\n云朵饭堂（南城店）\n原价 ¥35.00\n打包费 ¥2\n配送费 ¥1.5\n已优惠 ¥11.01\n实付款 ¥27.49\n提交订单',
  {platform: 0, shop: '云朵饭堂（南城店）', cents: 2749, candidates: [2749], evidence: '实付'});
check('美团外卖\n商家名称：南风面馆\n需支付\n￥ １８．９０\n确认支付',
  {platform: 1, shop: '南风面馆', cents: 1890, evidence: '应付'});
check('淘宝闪购\n美团外卖\n合计 26.50\n应付 19.99\n实付款 ¥19.99',
  {platform: null, cents: 1999, candidates: [1999,2650]});
check('总计 ¥21.90\n需支付 ¥20.90\n实付 \n 23.30 元',
  {cents: null, evidence: '金额冲突', candidates: [2090,2330,2190]});
check('蓝莓烘焙（新城店）\n青禾小馆（湖畔店）', {shop: ''});
check('收货人：张先生 13812345678\n地址：云路108号201室\n门店：13812345678\n实付 18.2',
  {shop: '', cents: 1820, candidates: [1820]});
check('美 团 外 卖\n店铺名称:豆豆咖啡 (西湖店)\n实际支付金额(元): 0.01', {platform: 1, shop: '豆豆咖啡（西湖店）', cents: 1});
check('饿了么\n实 付：￥ 2 0 . 9 0', {platform: 0, cents: null});

for (const [text, cents] of [
  ['实付0元', 0], ['实付0.10', 10], ['实 付： ￥ 1 . 2',120], ['实付 20', 2000],
  ['需付 ¥55.5', 5550], ['应付款合计：100.01元',10001], ['还需支付 6.6 元', 660],
  ['在线支付 ¥ 2.09', 209], ['合计\n¥\n19.00',1900], ['支付金额：人民币 7.60 元',760],
  ['券后价 ¥19.80',1980], ['优惠后实付 28.85',2885], ['实付（含配送费¥2）¥17',1700],
  ['¥28.9 提交订单',2890], ['提交订单 ￥ 27',2700], ['¥25.50\n去支付',2550],
  ['¥23.80\n已优惠¥7.20\n提交订单',2380], ['已优惠 ¥10 ¥21.95 提交订单',2195],
  ['商品合计 38.50\n合计 32.70\n已优惠 5.80 提交订单',3270],
  ['实付 ¥15.90 已优惠 ¥6.00\n提交订单',1590], ['总计：9.05 元',905],
  ['配送费￥1.0\n¥6.50\n提交订单',650],
  ['商品小计 ¥38\n优惠合计 ¥8\n实付 ¥30',3000],
  ['美团\n神券后 ¥22.80\n应付 24.50',2450]
]) check(text, {cents});

for (const input of [
  '', null, undefined, {}, 25, '开通会员可省 15.00', '订单号：20261230000123',
  '打包费 ¥2.00 提交订单','已优惠\n¥8.00\n提交订单','配送费¥3.5\n提交订单',
  '运费合计 ￥5', '优惠合计 12.00', '商品合计 28.80', '餐品合计 ¥18.80',
  '优惠后满20元包邮', '商品小计￥21.00\n起送 ¥30.00', '合计 3 件商品',
  '合计 1人', '合计 1.2 公里', '待支付 09:50', '实付 13800000000', '实付 138****1234',
  '应付 2026-12-30', '合计 23号楼', '合计 2.5折', '实付 6.789', '实付 12,800',
  '实付 -￥5.00', '已优惠 -6.00 提交订单', '预估送达 20:18 提交订单', '原价¥39 提交订单',
  '收货地址 16号 10楼', '18.00元起送 提交订单', '首单实付¥0.01', '已有 42 人付款',
  '实付 ¥2 0.90 提交订单','需支付 134 5678 0001', '合计：¥1.0 8', '鱼香肉丝 券后价 ¥12.0',
  '单品券后价 18.50元', '商品优惠后 ¥26.90', '实付 20.00 0', '应付 2/人', '合计 1.2kg', '满30减8', '红包抵扣￥8 提交订单', '打包费 2\n优惠 8\n配送费 0',
  '原价 ¥59.99\n商品合计 49.99\n配送费 4\n已省 12.50\n提交订单'
]) check(input, {cents: null, candidates: [], evidence:''});

console.log('Passed ' + passed + ' synthetic OCR cases.');
