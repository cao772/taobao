// Parses untrusted OCR text locally. Only fixed labels, amounts and a conservative
// store name leave this function. The caller should confirm the order and address.
(function (root) {
  'use strict';

  function identifyPlatform(text) {
    const letters = text.replace(/[ \t]/g, '');
    const taobao = /淘宝闪购|饿了么|淘宝外卖/.test(letters);
    const meituan = /美团外卖|美团专送|美团神券|美团红包/.test(letters);
    if (taobao || meituan) return taobao === meituan ? null : taobao ? 0 : 1;
    const tb = /(?:^|\n)淘宝(?:\n|$)/.test(letters);
    const mt = /(?:^|\n)美团(?:\n|$)/.test(letters);
    return tb === mt ? null : tb ? 0 : 1;
  }

  function identifyStore(lines) {
    const named = new Set();
    const branches = new Set();
    for (const row of lines) {
      const line = row.replace(/^(?:美团外卖|淘宝闪购|饿了么)[ ·|>]+/, '')
        .replace(/[ >›»]+$/, '');
      const label = line.match(/^(?:店铺名称|门店名称|商家名称|商户名称|店名|门店|店铺|商家)\s*:\s*(.+)$/);
      const name = (label ? label[1] : line).trim();
      if (name.length < 2 || name.length > 40 ||
          !/^[\u3400-\u9fffA-Za-z0-9()·&' .-]+$/.test(name) ||
          /\d{4}|\d+号(?:楼|房|室)?|\d+室|收货|联系人|先生|女士|地址|电话|手机|配送至|送至|住址|单元|宿舍|姓名|订单|优惠|红包|实付|金额|支付|取餐|配送费|外卖|闪购|到店自取/.test(name)) continue;
      const branch = /^.+\([^()]{1,20}店\)$/.test(name);
      if (!label && !branch) continue;
      if (!/[\u3400-\u9fffA-Za-z]/.test(name)) continue;
      const clean = branch ? name.replace(/\s*\(/, '（').replace(')', '）') : name;
      (label ? named : branches).add(clean);
    }
    const result = named.size ? named : branches;
    return result.size === 1 ? Array.from(result)[0] : '';
  }

  // Priority reflects what is known: an explicit settlement amount beats a
  // general total, and a coupon estimate is weaker than either.
  const labels = [
    [/实(?:际)?付(?:款)?(?:金额|总金额|总额|合计|价)?$|实际支付(?:金额|总额)?$/, 4, '实付'],
    [/(?:还需|仍需|需要|需|应|待)(?:要)?(?:支付|付)(?:款)?(?:金额|总金额|总额|合计)?$/, 4, '应付'],
    [/(?:最终支付|本次支付|在线支付|支付金额|付款金额|应缴金额)$/, 4, '支付金额'],
    [/(?:合计|总计)(?:金额|实付款|应付)?$/, 3, '合计'],
    [/(?:券后|折后|优惠后)(?:到手)?(?:价|金额|价格)?$/, 2, '券后'],
    [/(?:提交订单|立即下单|确认下单|确认订单|去支付|立即支付|确认支付|去付款|去结算)$/, 3, '下单按钮']
  ];
  const button = /^(?:提交订单|立即下单|确认下单|去支付|立即支付|确认支付|去付款|去结算)/;
  const unrelated = /(?:商品|餐品|菜品|餐费|菜金|费用|加购|运费|打包|包装|配送|服务费|小计|原价|划线价|优惠金额|优惠|已减|已省|已抵|共减|抵扣|红包|起送|门槛|满减|满|补贴|返现|返还|奖励|膨胀|开通|购买|会员|另付|分期|首单|新客|新用户|余额|积分|每份)(?:费|金额|价格|使用后|后)?$/;

  function classify(prefix, suffix, formatted, symbol) {
    // Do not turn a split number, phone or order ID into a partial price.
    if (/^\s*\d/.test(suffix) || (!symbol && /\d[ \t]+$/.test(prefix))) return null;
    // '实付（含配送费¥2）¥17' and '实付(元):17' are common receipt layouts.
    const left = prefix.replace(/\s+/g, '').replace(/人民币$/, '').replace(/[:：,，|·]+$/, '')
      .replace(/\((?:元|含配送费|含包装费|含打包费|已优惠|含运费)[^()]{0,20}\)$/, '')
      .replace(/[:：,，|·]+$/, '');
    const right = suffix.replace(/\s+/g, '');
    if (/[+−–—\-×*/￥¥.]$/.test(left) ||
        /^(?:[.%折件份张个杯盒袋瓶包斤克公里时分秒天次号室层栋单人桌位楼星×*/]|[,，:：/\-]\d|起(?:送|售|价)?|减\d|立减|返\d|送\d|[a-zA-Z])/.test(right)) return null;

    for (const [pattern, priority, evidence] of labels) {
      const match = left.match(pattern);
      if (!match) continue;
      const preceding = left.slice(0, match.index);
      // Item/coupon subtotals and conditional offers are not payable totals.
      if (unrelated.test(preceding) && !(/(?:优惠后|折扣后)$/.test(preceding) && priority === 4)) return null;
      if (priority < 4 && /(?:配送费|餐盒费|包装费|打包费|商品小计|合计已优惠|服务费|已优惠|优惠明细)$/.test(preceding)) return null;
      if (evidence === '下单按钮' && !formatted) return null;
      if (evidence === '券后') {
        // A coupon price within a dish row is not the cost of a basket.
        const row = prefix.trimEnd().split('\n').pop().replace(/\s+/g, '');
        if (!/^(?:本单|订单|预计|预估|合计|总计|神|用)?(?:券后|折后|优惠后)/.test(row)) return null;
      }
      return {priority, evidence};
    }

    // A lone total often appears immediately before the order button.
    // Require formatting plus a boundary, never the nearest arbitrary number.
    const lastLine = prefix.split('\n').pop().trim();
    if (!formatted || unrelated.test(left) || (lastLine && !/[\d元|·]$/.test(lastLine))) return null;
    const following = right.replace(/^(?:已优惠|已省|已减|共优惠|共省|共减)[:：]?[-−]?¥?\d{1,4}(?:\.\d{1,2})?元?/, '');
    return button.test(following) ? {priority: 3, evidence: '下单按钮'} : null;
  }

  function parseShot(text) {
    const normalized = typeof text === 'string' ? text.slice(0, 40000).normalize('NFKC') : '';
    const lines = normalized.replace(/[\u200B-\u200F\uFEFF]/g, '').split(/[\r\n]+/)
      .map(line => line.trim()).filter(Boolean);
    const source = lines.join('\n');
    const amounts = new Map();
    const money = /(¥\s*)?(\d+)(?:[ \t]*\.[ \t]*(\d+))?([ \t]*元)?/g;
    let match;
    while ((match = money.exec(source))) {
      const [, symbol, whole, fraction, yuan] = match;
      if (whole.length > 4 || (whole.length > 1 && whole[0] === '0') ||
          (fraction && fraction.length > 2)) continue;
      const prefix = source.slice(Math.max(0, match.index - 100), match.index);
      const suffix = source.slice(money.lastIndex, money.lastIndex + 60);
      const item = classify(prefix, suffix, !!(symbol || fraction || yuan), symbol);
      if (!item) continue;
      const value = Number(whole) * 100 + Number(((fraction || '') + '00').slice(0, 2));
      const old = amounts.get(value);
      if (!old || old.priority < item.priority) amounts.set(value, item);
    }
    const candidates = Array.from(amounts.keys()).sort((a, b) => amounts.get(b).priority - amounts.get(a).priority);
    const top = amounts.get(candidates[0]);
    const conflict = candidates.length > 1 && top.priority === amounts.get(candidates[1]).priority;
    return {
      platform: identifyPlatform(source),
      cents: top && !conflict ? candidates[0] : null,
      candidates,
      evidence: conflict ? '金额冲突' : top ? top.evidence : '',
      shop: identifyStore(lines)
    };
  }

  root.parseShot = parseShot;
})(globalThis);
