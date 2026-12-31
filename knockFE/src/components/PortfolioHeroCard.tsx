import React from 'react';
import { useNavigate } from 'react-router-dom';
import './PortfolioHeroCard.css';

interface PortfolioHeroCardProps {
  pending?: boolean;
  totalValue: number;
  totalProfitLoss: number;
  activeAlertsCount: number;
}

const PortfolioHeroCard: React.FC<PortfolioHeroCardProps> = ({
  pending,
  totalValue,
  totalProfitLoss,
  activeAlertsCount,
}) => {
  const navigate = useNavigate();
  const isProfit = totalProfitLoss >= 0;

  return (
    <div className="portfolio-hero">
      <div 
        className="hero-main-card clickable"
        onClick={() => navigate('/portfolio/analysis/value')}
      >
        <div className="hero-label">총 평가액</div>
        <div className="hero-value">{pending ? '시세 대기 중' : totalValue.toLocaleString() + '원'}</div>
      </div>
      <div className="hero-secondary-cards">
        <div 
          className="hero-secondary-card clickable"
          onClick={() => navigate('/portfolio/analysis/profit')}
        >
          <div className="secondary-label">전체 손익</div>
          <div className={`secondary-value ${isProfit ? 'profit' : 'loss'}`}>
            {pending ? '시세 대기 중' : (isProfit ? '+' : '') + totalProfitLoss.toLocaleString() + '원'}
          </div>
        </div>
        <div className="hero-secondary-card">
          <div className="secondary-label">활성 알림</div>
          <div className="secondary-value neutral">{activeAlertsCount}개</div>
        </div>
      </div>
    </div>
  );
};

export default PortfolioHeroCard;
