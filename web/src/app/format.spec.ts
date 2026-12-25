import { cents, compactIban, groupedIban } from './format';

describe('amounts', () => {
  it.each([['12', 1200], ['12,5', 1250], ['12.50', 1250], [' 0,07 ', 7], ['0', 0], ['999999999,99', 99999999999]])('%s', (text, expected) => {
    expect(cents(text)).toBe(expected);
  });

  it.each(['', '-1', '1.234', '1.234,50', '12,345', '1e3', '12 €', 'abc', ',5'])('%s is not one we can be sure of', text => {
    expect(cents(text)).toBeNull();
  });
});

describe('IBAN', () => {
  it('is written in groups of four and read without them', () => {
    expect(groupedIban('ES7090010000000000000001')).toBe('ES70 9001 0000 0000 0000 0001');
    expect(compactIban(' es70 9001 0000 0000 0000 0001')).toBe('ES7090010000000000000001');
  });
});
