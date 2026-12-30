const assert = require('node:assert/strict');
const { compare, amount } = require('./compare.js');
require('../logic/parser.js');

async function test() {
  assert.equal(amount('0'), 0);
  assert.equal(amount('20.5'), 2050);
  assert.equal(amount('0.03'), 3);
  for (const s of ['', '-1', '1.555', 'e', '#1', '1e1', '2元']) assert.equal(amount(s), null);
  const text = ['淘宝闪购\n店名：示例烤肉\n实付 ¥18.99\n已省 ¥3', '美团外卖\n联系人：示例用户\n应付 ¥22.50'];
  const both = text.map(globalThis.parseShot);
  const trial = async (answers, data, files = [], log = []) => {
    let i = 0;
    await compare(files, async prompt => {
      log.push(prompt);
      assert.ok(answers.length);
      return answers.shift();
    }, () => data[i++], line => log.push(line));
    assert.equal(i, 2);
    assert.equal(answers.length, 0);
    return log.join('\n');
  };
  const usb = await trial(['', '#1', '', '#1', 'y', 'y', ''], both);
  assert.match(usb, /淘宝闪购更省，少付 ¥3.51/);
  assert.doesNotMatch(usb, /示例烤肉|示例用户/);
  assert.equal(usb.match(/按回车截取/g).length, 2);
  const withFee = await trial(['#1', '#1', 'y', 'y', '4 0'], both, ['a','b']);
  assert.match(withFee, /美团外卖更省，少付 ¥0.49/);
  const manual = await trial(['#1', '21.90', '20.80', 'y', 'y', ''], [{}, {}], ['a', 'b']);
  assert.match(manual, /美团外卖更省，少付 ¥1.10/);
  assert.doesNotMatch(manual, /按回车截取/);
  const tie = await trial(['0', '0.00', 'y', 'y', ''], [{}, {}], ['a', 'b']);
  assert.match(tie, /两边应付相同/);
  for (const answers of [['n'], ['y', '']]) {
    const log = [];
    await assert.rejects(trial(['#1', '#1', ...answers], both, ['a', 'b'], log), /已取消/);
    assert.doesNotMatch(log.join(''), /更省|应付相同/);
  }
  await assert.rejects(trial(['n'], both.slice().reverse(), ['a', 'b']), /已取消/);
  console.log('金额、候选、确认、取消、平台不符与隐私检查已通过。');
}
test().catch(error => { console.error(error); process.exitCode = 1; });
