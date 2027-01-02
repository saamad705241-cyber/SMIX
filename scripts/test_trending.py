import datetime as dt
import unittest
from trending import build


class ChartTest(unittest.TestCase):
    def test_movement_and_freshness(self):
        now=dt.datetime(2027,1,2,18,tzinfo=dt.timezone.utc)
        feed=dict(updated='Sat, 2 Jan 2027 17:00:00 +0000',results=[
            dict(id=i,name=str(i),artistName='Artist',releaseDate=date)
            for i,date in enumerate(['2026-12-28','2027-01-01','2026-11-10'])])
        a=build(feed,[],{},now)
        self.assertEqual(['1','0'],[x['id'] for x in a['new']['songs']])
        self.assertFalse(a['reels']['songs'])
        feed['results'].reverse()
        b=build(feed,[dict(title='Song',artist='Artist',dateAdded='2027-01-01')],a,now)
        self.assertEqual([2,0,-2],[x['movement'] for x in b['top']['songs']])
        self.assertIsNone(b['reels']['songs'][0]['movement'])
        with self.assertRaises(ValueError): build(feed,[],a,now+dt.timedelta(days=2))


if __name__=='__main__': unittest.main()
